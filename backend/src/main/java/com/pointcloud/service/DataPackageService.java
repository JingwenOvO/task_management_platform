package com.pointcloud.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pointcloud.domain.DatasetStatus;
import com.pointcloud.dto.DataGroupResponse;
import com.pointcloud.dto.DataPackageFrameResponse;
import com.pointcloud.dto.DataPackageResponse;
import com.pointcloud.dto.DataPackageUploadProgressResponse;
import com.pointcloud.dto.DataPackageProgressRow;
import com.pointcloud.dto.PageRequest;
import com.pointcloud.dto.PageResponse;
import com.pointcloud.entity.DataFrameRecord;
import com.pointcloud.entity.DataGroup;
import com.pointcloud.entity.DataPackage;
import com.pointcloud.entity.TaskType;
import com.pointcloud.entity.UserAccount;
import com.pointcloud.mapper.DataFrameMapper;
import com.pointcloud.mapper.DataGroupMapper;
import com.pointcloud.mapper.DataPackageMapper;
import com.pointcloud.repository.TaskTypeRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.core.task.TaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.annotation.PostConstruct;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** 基于 MyBatis-Plus 的待处理数据包上传、解析与查询服务。 */
@Service
public class DataPackageService {

    private static final String POINT_CLOUD_POSE = "POINT_CLOUD_POSE";
    private static final int MAX_ARCHIVE_ENTRIES = 100_000;
    private static final long MAX_EXTRACTED_BYTES = 20L * 1024 * 1024 * 1024;

    private final DataPackageMapper packageMapper;
    private final DataGroupMapper groupMapper;
    private final DataFrameMapper frameMapper;
    private final TaskTypeRepository taskTypeRepository;
    private final UserManagementService userManagementService;
    private final DatasetUploadProgressStore progressStore;
    private final TaskExecutor datasetUploadExecutor;
    private final TransactionTemplate transactionTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final OverviewSnapshotCache overviewCache;

    @Value("${app.storage.root}")
    private String storageRoot;

    private Path rootPath;

    public DataPackageService(DataPackageMapper packageMapper, DataGroupMapper groupMapper,
                              DataFrameMapper frameMapper, TaskTypeRepository taskTypeRepository,
                              UserManagementService userManagementService, DatasetUploadProgressStore progressStore,
                              @Qualifier("datasetUploadExecutor") TaskExecutor datasetUploadExecutor,
                              TransactionTemplate transactionTemplate, JdbcTemplate jdbcTemplate, OverviewSnapshotCache overviewCache) {
        this.packageMapper = packageMapper;
        this.groupMapper = groupMapper;
        this.frameMapper = frameMapper;
        this.taskTypeRepository = taskTypeRepository;
        this.userManagementService = userManagementService;
        this.progressStore = progressStore;
        this.datasetUploadExecutor = datasetUploadExecutor;
        this.transactionTemplate = transactionTemplate;
        this.jdbcTemplate = jdbcTemplate;
        this.overviewCache = overviewCache;
    }

    @PostConstruct
    void initializeStorage() throws IOException {
        rootPath = Paths.get(storageRoot).toAbsolutePath().normalize();
        Files.createDirectories(rootPath.resolve("source"));
        Files.createDirectories(rootPath.resolve("temporary"));
    }

    public DataPackageResponse startUpload(Long uploaderId, MultipartFile archive) {
        validateArchive(archive);
        String originalFilename = archive.getOriginalFilename();
        String packageName = originalFilename.substring(0, originalFilename.length() - 4);
        if (packageMapper.selectCount(new LambdaQueryWrapper<DataPackage>()
                .eq(DataPackage::getPackageName, packageName)) > 0) {
            throw new IllegalArgumentException("数据包包名已存在：" + packageName);
        }
        UserAccount uploader = userManagementService.getUser(uploaderId);
        TaskType taskType = taskTypeRepository.findByCodeAndEnabledTrue(POINT_CLOUD_POSE)
                .orElseThrow(() -> new IllegalArgumentException("任务类型不存在或已停用"));
        LocalDateTime now = LocalDateTime.now();
        DataPackage dataPackage = new DataPackage();
        dataPackage.setPackageName(packageName);
        dataPackage.setOriginalFilename(originalFilename);
        dataPackage.setTaskTypeId(taskType.getId());
        dataPackage.setUploadedBy(uploader.getId());
        dataPackage.setStatus(DatasetStatus.UPLOADING);
        dataPackage.setCreatedAt(now);
        dataPackage.setUpdatedAt(now);
        packageMapper.insert(dataPackage);

        Path stagingDirectory = rootPath.resolve("temporary").resolve("package-" + dataPackage.getId() + "-" + UUID.randomUUID());
        try {
            Files.createDirectories(stagingDirectory);
            Path archivePath = stagingDirectory.resolve("original.zip");
            try (InputStream input = archive.getInputStream()) {
                Files.copy(input, archivePath);
            }
            progressStore.start(dataPackage.getId());
            datasetUploadExecutor.execute(() -> processUpload(dataPackage.getId(), stagingDirectory));
            return toResponse(dataPackage, taskType.getCode());
        } catch (IOException exception) {
            cleanupPath(stagingDirectory, exception);
            markPackageFailed(dataPackage.getId(), exception.getMessage());
            throw new IllegalArgumentException("数据包上传失败：" + exception.getMessage(), exception);
        }
    }

    public DataPackageUploadProgressResponse getUploadProgress(Long packageId) {
        DataPackage dataPackage = requirePackage(packageId);
        DataPackageUploadProgressResponse current = progressStore.get(packageId);
        if (current != null) return current;
        long frameCount = frameMapper.countByPackageId(packageId);
        if (dataPackage.getStatus() == DatasetStatus.READY) {
            return new DataPackageUploadProgressResponse(packageId, DatasetStatus.READY, "解析完成",
                    frameCount, frameCount, 100, null);
        }
        if (dataPackage.getStatus() == DatasetStatus.FAILED) {
            return new DataPackageUploadProgressResponse(packageId, DatasetStatus.FAILED, "解析失败",
                    0, 0, 0, dataPackage.getFailureReason());
        }
        return new DataPackageUploadProgressResponse(packageId, dataPackage.getStatus(), "等待解析",
                0, 0, 0, null);
    }

    @Transactional
    public void deletePackage(Long packageId) {
        DataPackage dataPackage = requirePackage(packageId);
        if (dataPackage.getStatus() == DatasetStatus.UPLOADING || dataPackage.getStatus() == DatasetStatus.PARSING) {
            throw new IllegalArgumentException("数据包正在处理，暂时不能删除");
        }
        List<String> submissionPaths = jdbcTemplate.queryForList(
                "SELECT s.archive_storage_path FROM task_submissions s " +
                        "INNER JOIN annotation_tasks t ON s.task_id = t.id " +
                        "INNER JOIN data_groups g ON t.group_id = g.id WHERE g.package_id = ?", String.class, packageId);
        List<Long> taskIds = jdbcTemplate.queryForList(
                "SELECT t.id FROM annotation_tasks t INNER JOIN data_groups g ON t.group_id = g.id WHERE g.package_id = ?",
                Long.class, packageId);
        for (Long taskId : taskIds) {
            jdbcTemplate.update("UPDATE annotation_task_frames SET current_submission_frame_id = NULL WHERE task_id = ?", taskId);
            List<Long> submissionIds = jdbcTemplate.queryForList("SELECT id FROM task_submissions WHERE task_id = ?", Long.class, taskId);
            for (Long submissionId : submissionIds) {
                jdbcTemplate.update("DELETE FROM task_reviews WHERE submission_id = ?", submissionId);
                jdbcTemplate.update("DELETE FROM task_submission_frames WHERE submission_id = ?", submissionId);
                jdbcTemplate.update("DELETE FROM task_submission_errors WHERE submission_id = ?", submissionId);
                jdbcTemplate.update("DELETE FROM task_submissions WHERE id = ?", submissionId);
            }
            jdbcTemplate.update("DELETE FROM task_assignment_logs WHERE task_id = ?", taskId);
            jdbcTemplate.update("DELETE FROM annotation_task_frames WHERE task_id = ?", taskId);
            jdbcTemplate.update("DELETE FROM annotation_tasks WHERE id = ?", taskId);
        }
        List<Long> groupIds = jdbcTemplate.queryForList("SELECT id FROM data_groups WHERE package_id = ?", Long.class, packageId);
        for (Long groupId : groupIds) jdbcTemplate.update("DELETE FROM data_frames WHERE group_id = ?", groupId);
        jdbcTemplate.update("DELETE FROM data_groups WHERE package_id = ?", packageId);
        packageMapper.deleteById(packageId);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
            @Override public void afterCommit() {
                cleanupDeletedStorage(dataPackage.getContentStoragePath(), submissionPaths);
                overviewCache.invalidate();
            }
        });
    }

    private void cleanupDeletedStorage(String contentStoragePath, List<String> submissionPaths) {
        try {
            if (contentStoragePath != null) deleteRecursively(rootPath.resolve(contentStoragePath).normalize());
            for (String submissionPath : submissionPaths) {
                if (submissionPath != null) {
                    Path archive = rootPath.resolve(submissionPath).normalize();
                    Path taskSubmissionDirectory = archive.getParent() == null ? null : archive.getParent().getParent();
                    deleteRecursively(taskSubmissionDirectory == null ? archive : taskSubmissionDirectory);
                }
            }
        } catch (IOException exception) {
            System.err.println("数据集记录已删除，但本地文件清理失败：" + exception.getMessage());
        }
    }

    private void processUpload(Long packageId, Path stagingDirectory) {
        Path finalDirectory = rootPath.resolve("source").resolve(String.valueOf(packageId));
        try {
            transactionTemplate.executeWithoutResult(status -> processUploadInTransaction(packageId, stagingDirectory, finalDirectory));
            overviewCache.invalidate();
        } catch (RuntimeException exception) {
            cleanupPath(finalDirectory, exception);
            cleanupPath(stagingDirectory, exception);
            markPackageFailed(packageId, exception.getMessage());
        }
    }

    private void processUploadInTransaction(Long packageId, Path stagingDirectory, Path finalDirectory) {
        try {
            DataPackage dataPackage = requirePackage(packageId);
            dataPackage.setStatus(DatasetStatus.PARSING);
            dataPackage.setUpdatedAt(LocalDateTime.now());
            packageMapper.updateById(dataPackage);
            progressStore.update(packageId, DatasetStatus.PARSING, "正在解压数据包", 0, 0);
            Path extractedPath = stagingDirectory.resolve("extracted");
            Path archivePath = stagingDirectory.resolve("original.zip");
            extractArchive(archivePath, extractedPath);
            progressStore.update(packageId, DatasetStatus.PARSING, "正在扫描数据结构", 0, 0);
            Path packageRoot = resolvePackageRoot(extractedPath);
            List<ParsedGroup> parsedGroups = scanHumanFrames(packageRoot);
            long totalFrames = parsedGroups.stream().mapToLong(group -> group.frames.size()).sum();
            progressStore.update(packageId, DatasetStatus.PARSING, "正在发布原始文件", 0, totalFrames);
            createPublishedContent(finalDirectory, archivePath, packageRoot, parsedGroups);
            Path finalArchive = finalDirectory.resolve("original.zip");
            dataPackage.setArchiveStoragePath(storageKey(finalArchive));
            dataPackage.setContentStoragePath(storageKey(finalDirectory));
            dataPackage.setSha256(sha256(finalArchive));
            dataPackage.setSizeBytes(Files.size(finalArchive));
            persistGroupsAndFrames(dataPackage, parsedGroups, totalFrames);
            dataPackage.setStatus(DatasetStatus.READY);
            dataPackage.setUpdatedAt(LocalDateTime.now());
            packageMapper.updateById(dataPackage);
            progressStore.complete(packageId, totalFrames);
            deleteRecursively(stagingDirectory);
        } catch (IOException exception) {
            throw new IllegalArgumentException("数据包解析失败：" + exception.getMessage(), exception);
        }
    }

    private void markPackageFailed(Long packageId, String reason) {
        DataPackage dataPackage = packageMapper.selectById(packageId);
        if (dataPackage == null) return;
        dataPackage.setStatus(DatasetStatus.FAILED);
        dataPackage.setFailureReason(reason == null ? "数据包解析失败" : reason);
        dataPackage.setUpdatedAt(LocalDateTime.now());
        packageMapper.updateById(dataPackage);
        progressStore.fail(packageId, dataPackage.getFailureReason());
    }

    @Transactional
    public DataPackageResponse upload(Long uploaderId, MultipartFile archive) {
        validateArchive(archive);
        String originalFilename = archive.getOriginalFilename();
        String packageName = originalFilename.substring(0, originalFilename.length() - 4);
        if (packageMapper.selectCount(new LambdaQueryWrapper<DataPackage>()
                .eq(DataPackage::getPackageName, packageName)) > 0) {
            throw new IllegalArgumentException("数据包包名已存在：" + packageName);
        }

        UserAccount uploader = userManagementService.getUser(uploaderId);
        TaskType taskType = taskTypeRepository.findByCodeAndEnabledTrue(POINT_CLOUD_POSE)
                .orElseThrow(() -> new IllegalArgumentException("任务类型不存在或已停用"));
        Path stagingDirectory = null;
        Path finalDirectory = null;
        boolean finalDirectoryCreated = false;
        try {
            stagingDirectory = rootPath.resolve("temporary").resolve(UUID.randomUUID().toString());
            Files.createDirectories(stagingDirectory);
            Path archivePath = stagingDirectory.resolve("original.zip");
            Path extractedPath = stagingDirectory.resolve("extracted");
            try (InputStream input = archive.getInputStream()) {
                Files.copy(input, archivePath);
            }
            extractArchive(archivePath, extractedPath);
            Path packageRoot = resolvePackageRoot(extractedPath);
            List<ParsedGroup> parsedGroups = scanHumanFrames(packageRoot);

            LocalDateTime now = LocalDateTime.now();
            DataPackage dataPackage = new DataPackage();
            dataPackage.setPackageName(packageName);
            dataPackage.setOriginalFilename(originalFilename);
            dataPackage.setTaskTypeId(taskType.getId());
            dataPackage.setUploadedBy(uploader.getId());
            dataPackage.setStatus(DatasetStatus.UPLOADING);
            dataPackage.setCreatedAt(now);
            dataPackage.setUpdatedAt(now);
            packageMapper.insert(dataPackage);

            finalDirectory = rootPath.resolve("source").resolve(String.valueOf(dataPackage.getId()));
            createPublishedContent(finalDirectory, archivePath, packageRoot, parsedGroups);
            finalDirectoryCreated = true;

            Path finalArchive = finalDirectory.resolve("original.zip");
            dataPackage.setArchiveStoragePath(storageKey(finalArchive));
            dataPackage.setContentStoragePath(storageKey(finalDirectory));
            dataPackage.setSha256(sha256(finalArchive));
            dataPackage.setSizeBytes(Files.size(finalArchive));
            persistGroupsAndFrames(dataPackage, parsedGroups);
            dataPackage.setStatus(DatasetStatus.READY);
            dataPackage.setUpdatedAt(LocalDateTime.now());
            packageMapper.updateById(dataPackage);
            overviewCache.invalidateAfterCommit();
            deleteRecursively(stagingDirectory);
            return toResponse(dataPackage, taskType.getCode());
        } catch (IOException exception) {
            cleanupPath(finalDirectory, exception);
            cleanupPath(stagingDirectory, exception);
            throw new IllegalArgumentException("数据包上传失败：" + exception.getMessage(), exception);
        } catch (RuntimeException exception) {
            cleanupPath(finalDirectory, exception);
            cleanupPath(stagingDirectory, exception);
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<DataPackageResponse> listPackages(Integer page, Integer pageSize) {
        int resolvedPage = PageRequest.page(page);
        int resolvedPageSize = PageRequest.size(pageSize);
        long total = packageMapper.selectCount(null);
        List<DataPackage> dataPackages = packageMapper.selectPageByCreatedAtDesc(
                (long) (resolvedPage - 1) * resolvedPageSize, resolvedPageSize);
        if (dataPackages.isEmpty()) return PageResponse.of(List.of(), total, resolvedPage, resolvedPageSize);

        List<Long> packageIds = dataPackages.stream().map(DataPackage::getId).collect(Collectors.toList());
        Map<Long, DataPackageProgressRow> progressByPackageId = new HashMap<>();
        for (DataPackageProgressRow row : packageMapper.selectProgressByPackageIds(packageIds)) {
            progressByPackageId.put(row.getPackageId(), row);
        }
        List<DataPackageResponse> records = dataPackages.stream().map(dataPackage -> {
            DataPackageProgressRow progress = progressByPackageId.get(dataPackage.getId());
            return toResponse(dataPackage, taskTypeCode(dataPackage.getTaskTypeId()), progress);
        }).collect(Collectors.toList());
        return PageResponse.of(records, total, resolvedPage, resolvedPageSize);
    }

    @Transactional(readOnly = true)
    public DataPackageResponse getPackage(Long packageId) {
        DataPackage dataPackage = requirePackage(packageId);
        return toResponse(dataPackage, taskTypeCode(dataPackage.getTaskTypeId()));
    }

    @Transactional(readOnly = true)
    public List<DataGroupResponse> listGroups(Long packageId) {
        requirePackage(packageId);
        return groupMapper.selectByPackageIdOrderByGroupName(packageId).stream()
                .map(group -> new DataGroupResponse(group.getId(), group.getGroupName(), group.getStoragePath(),
                        group.getHumanStoragePath(), group.getFrameCount()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<DataPackageFrameResponse> listFrames(Long packageId, Long groupId) {
        DataGroup group = groupMapper.selectById(groupId);
        if (group == null || !packageId.equals(group.getPackageId())) {
            throw new IllegalArgumentException("数据组不属于指定数据包");
        }
        return frameMapper.selectByGroupIdOrderByFrameName(groupId).stream()
                .map(frame -> new DataPackageFrameResponse(frame.getId(), frame.getFrameName(), frame.getSourceFilename(),
                        frame.getSourceFormat(), frame.getStoragePath(), frame.getSizeBytes(), frame.getSha256()))
                .collect(Collectors.toList());
    }

    private void persistGroupsAndFrames(DataPackage dataPackage, List<ParsedGroup> parsedGroups) {
        persistGroupsAndFrames(dataPackage, parsedGroups, -1);
    }

    private void persistGroupsAndFrames(DataPackage dataPackage, List<ParsedGroup> parsedGroups, long totalFrames) {
        long processedFrames = 0;
        for (ParsedGroup parsed : parsedGroups) {
            LocalDateTime now = LocalDateTime.now();
            String groupStoragePath = "source/" + dataPackage.getId() + "/" + parsed.groupName;
            DataGroup group = new DataGroup();
            group.setPackageId(dataPackage.getId());
            group.setGroupName(parsed.groupName);
            group.setStoragePath(groupStoragePath);
            group.setHumanStoragePath(groupStoragePath + "/human");
            group.setFrameCount(parsed.frames.size());
            group.setCreatedAt(now);
            group.setUpdatedAt(now);
            groupMapper.insert(group);
            for (ParsedFrame parsedFrame : parsed.frames) {
                DataFrameRecord frame = new DataFrameRecord();
                frame.setGroupId(group.getId());
                frame.setFrameName(parsedFrame.frameName);
                frame.setSourceFilename(parsedFrame.sourceFilename);
                frame.setSourceFormat("OBJ");
                frame.setStoragePath(group.getHumanStoragePath() + "/" + parsedFrame.sourceFilename);
                frame.setSha256(parsedFrame.sha256);
                frame.setSizeBytes(parsedFrame.sizeBytes);
                frame.setCreatedAt(now);
                frame.setUpdatedAt(now);
                frameMapper.insert(frame);
                processedFrames++;
                if (totalFrames >= 0) progressStore.update(dataPackage.getId(), DatasetStatus.PARSING,
                        "正在写入帧记录", processedFrames, totalFrames);
            }
        }
    }

    private void createPublishedContent(Path finalDirectory, Path archivePath, Path packageRoot,
                                        List<ParsedGroup> parsedGroups) throws IOException {
        Files.createDirectories(finalDirectory);
        Files.move(archivePath, finalDirectory.resolve("original.zip"));
        for (ParsedGroup group : parsedGroups) {
            Path targetHuman = finalDirectory.resolve(group.groupName).resolve("human");
            Files.createDirectories(targetHuman);
            for (ParsedFrame frame : group.frames) {
                Files.copy(packageRoot.resolve(group.groupName).resolve("human").resolve(frame.sourceFilename),
                        targetHuman.resolve(frame.sourceFilename), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private DataPackageResponse toResponse(DataPackage dataPackage, String taskTypeCode) {
        return new DataPackageResponse(dataPackage.getId(), dataPackage.getPackageName(), dataPackage.getOriginalFilename(),
                taskTypeCode, dataPackage.getStatus(), groupMapper.countByPackageId(dataPackage.getId()),
                frameMapper.countByPackageId(dataPackage.getId()), 0L, 0L, dataPackage.getArchiveStoragePath(),
                dataPackage.getContentStoragePath(), dataPackage.getFailureReason(), dataPackage.getCreatedAt());
    }

    private DataPackageResponse toResponse(DataPackage dataPackage, String taskTypeCode, DataPackageProgressRow progress) {
        long groupCount = progress == null || progress.getGroupCount() == null ? 0L : progress.getGroupCount();
        long frameCount = progress == null || progress.getFrameCount() == null ? 0L : progress.getFrameCount();
        long submittedFrameCount = progress == null || progress.getSubmittedFrameCount() == null ? 0L : progress.getSubmittedFrameCount();
        long completedFrameCount = progress == null || progress.getCompletedFrameCount() == null ? 0L : progress.getCompletedFrameCount();
        return new DataPackageResponse(dataPackage.getId(), dataPackage.getPackageName(), dataPackage.getOriginalFilename(),
                taskTypeCode, dataPackage.getStatus(), groupCount, frameCount, submittedFrameCount, completedFrameCount,
                dataPackage.getArchiveStoragePath(), dataPackage.getContentStoragePath(), dataPackage.getFailureReason(), dataPackage.getCreatedAt());
    }

    private DataPackage requirePackage(Long packageId) {
        DataPackage dataPackage = packageMapper.selectById(packageId);
        if (dataPackage == null) {
            throw new IllegalArgumentException("数据包不存在");
        }
        return dataPackage;
    }

    private String taskTypeCode(Long taskTypeId) {
        TaskType taskType = taskTypeRepository.findById(taskTypeId)
                .orElseThrow(() -> new IllegalStateException("数据包关联的任务类型不存在"));
        return taskType.getCode();
    }

    private void validateArchive(MultipartFile archive) {
        if (archive == null || archive.isEmpty()) {
            throw new IllegalArgumentException("请选择非空 ZIP 数据包");
        }
        String filename = archive.getOriginalFilename();
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".zip")) {
            throw new IllegalArgumentException("原始数据必须以 ZIP 压缩包上传");
        }
    }

    private Path resolvePackageRoot(Path extractedPath) throws IOException {
        try (Stream<Path> paths = Files.list(extractedPath)) {
            List<Path> topDirectories = paths.filter(Files::isDirectory).collect(Collectors.toList());
            if (topDirectories.size() == 1) {
                Path wrapper = topDirectories.get(0);
                try (Stream<Path> children = Files.list(wrapper)) {
                    if (children.filter(Files::isDirectory).anyMatch(path -> Files.isDirectory(path.resolve("human")))) {
                        return wrapper;
                    }
                }
            }
        }
        return extractedPath;
    }

    private List<ParsedGroup> scanHumanFrames(Path packageRoot) throws IOException {
        try (Stream<Path> paths = Files.list(packageRoot)) {
            List<Path> groupDirectories = paths.filter(Files::isDirectory)
                    .sorted(Comparator.comparing(path -> path.getFileName().toString())).collect(Collectors.toList());
            if (groupDirectories.isEmpty()) {
                throw new IllegalArgumentException("数据包应使用 包名/小组/human/点云.obj 的目录结构");
            }
            List<ParsedGroup> groups = new ArrayList<>();
            Set<String> names = new HashSet<>();
            for (Path groupDirectory : groupDirectories) {
                String groupName = groupDirectory.getFileName().toString();
                if (!names.add(groupName)) {
                    throw new IllegalArgumentException("存在重复的数据组名：" + groupName);
                }
                Path humanDirectory = groupDirectory.resolve("human");
                if (!Files.isDirectory(humanDirectory)) {
                    throw new IllegalArgumentException("数据组 " + groupName + " 缺少 human 文件夹");
                }
                List<ParsedFrame> frames = new ArrayList<>();
                try (Stream<Path> files = Files.list(humanDirectory)) {
                    for (Path file : files.filter(Files::isRegularFile)
                            .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".obj"))
                            .sorted(Comparator.comparing(path -> path.getFileName().toString())).collect(Collectors.toList())) {
                        String filename = file.getFileName().toString();
                        String frameName = filename.substring(0, filename.length() - 4);
                        if (frameName.isEmpty() || !hasVertex(file)) {
                            throw new IllegalArgumentException("点云 OBJ 无有效顶点或帧名为空：" + filename);
                        }
                        frames.add(new ParsedFrame(frameName, filename, sha256(file), Files.size(file)));
                    }
                }
                if (frames.isEmpty()) {
                    throw new IllegalArgumentException("数据组 " + groupName + " 的 human 文件夹中没有 OBJ 点云文件");
                }
                groups.add(new ParsedGroup(groupName, frames));
            }
            return groups;
        }
    }

    private void extractArchive(Path archivePath, Path extractedPath) throws IOException {
        Files.createDirectories(extractedPath);
        int entryCount = 0;
        long totalBytes = 0;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(archivePath)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entryCount > MAX_ARCHIVE_ENTRIES) throw new IllegalArgumentException("压缩包文件数量超过允许上限");
                Path target = extractedPath.resolve(entry.getName().replace('\\', '/')).normalize();
                if (!target.startsWith(extractedPath)) throw new IllegalArgumentException("压缩包包含越界路径");
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (java.io.OutputStream output = Files.newOutputStream(target)) {
                    int read;
                    while ((read = zip.read(buffer)) >= 0) {
                        totalBytes += read;
                        if (totalBytes > MAX_EXTRACTED_BYTES) throw new IllegalArgumentException("压缩包解压后的总大小超过允许上限");
                        output.write(buffer, 0, read);
                    }
                }
            }
        }
    }

    private boolean hasVertex(Path objPath) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(objPath, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("v ") && line.trim().split("\\s+").length >= 4) return true;
            }
        }
        return false;
    }

    private String sha256(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) >= 0) digest.update(buffer, 0, read);
            StringBuilder result = new StringBuilder();
            for (byte item : digest.digest()) result.append(String.format("%02x", item));
            return result.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("运行环境不支持 SHA-256", exception);
        }
    }

    private String storageKey(Path path) {
        return rootPath.relativize(path.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    private void cleanupPath(Path path, Throwable ignored) {
        try { deleteRecursively(path); } catch (IOException cleanupFailure) { if (ignored != null) ignored.addSuppressed(cleanupFailure); }
    }

    private void deleteRecursively(Path path) throws IOException {
        if (path == null || !Files.exists(path)) return;
        try (Stream<Path> paths = Files.walk(path)) {
            for (Path item : paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) Files.deleteIfExists(item);
        }
    }

    private static class ParsedGroup {
        private final String groupName;
        private final List<ParsedFrame> frames;
        private ParsedGroup(String groupName, List<ParsedFrame> frames) { this.groupName = groupName; this.frames = frames; }
    }

    private static class ParsedFrame {
        private final String frameName;
        private final String sourceFilename;
        private final String sha256;
        private final long sizeBytes;
        private ParsedFrame(String frameName, String sourceFilename, String sha256, long sizeBytes) {
            this.frameName = frameName; this.sourceFilename = sourceFilename; this.sha256 = sha256; this.sizeBytes = sizeBytes;
        }
    }
}
