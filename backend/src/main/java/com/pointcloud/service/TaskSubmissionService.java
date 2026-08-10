package com.pointcloud.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pointcloud.domain.SubmissionStatus;
import com.pointcloud.domain.TaskStatus;
import com.pointcloud.dto.SubmissionResponse;
import com.pointcloud.entity.AnnotationTaskFrameRecord;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.entity.DataFrameRecord;
import com.pointcloud.entity.DataGroup;
import com.pointcloud.entity.DataPackage;
import com.pointcloud.entity.TaskSubmissionErrorRecord;
import com.pointcloud.entity.TaskSubmissionFrameRecord;
import com.pointcloud.entity.TaskSubmissionRecord;
import com.pointcloud.mapper.AnnotationTaskFrameMapper;
import com.pointcloud.mapper.AnnotationTaskMapper;
import com.pointcloud.mapper.DataFrameMapper;
import com.pointcloud.mapper.DataGroupMapper;
import com.pointcloud.mapper.DataPackageMapper;
import com.pointcloud.mapper.TaskSubmissionErrorMapper;
import com.pointcloud.mapper.TaskSubmissionFrameMapper;
import com.pointcloud.mapper.TaskSubmissionMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.PostConstruct;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import java.util.stream.Stream;

/** Handles a partial result ZIP using the data_frames -> annotation_task_frames mapping. */
@Service
public class TaskSubmissionService {
    private final AnnotationTaskMapper taskMapper;
    private final AnnotationTaskFrameMapper taskFrameMapper;
    private final DataFrameMapper frameMapper;
    private final DataGroupMapper groupMapper;
    private final DataPackageMapper packageMapper;
    private final TaskSubmissionMapper submissionMapper;
    private final TaskSubmissionFrameMapper submissionFrameMapper;
    private final TaskSubmissionErrorMapper submissionErrorMapper;
    private final ObjectMapper objectMapper;
    private final TaskProgressService taskProgressService;
    private final OverviewSnapshotCache overviewCache;

    @Value("${app.storage.root}") private String storageRoot;
    private Path root;

    public TaskSubmissionService(AnnotationTaskMapper taskMapper, AnnotationTaskFrameMapper taskFrameMapper,
                                 DataFrameMapper frameMapper, TaskSubmissionMapper submissionMapper,
                                 TaskSubmissionFrameMapper submissionFrameMapper,
                                 TaskSubmissionErrorMapper submissionErrorMapper, ObjectMapper objectMapper,
                                 DataGroupMapper groupMapper, DataPackageMapper packageMapper,
                                 TaskProgressService taskProgressService, OverviewSnapshotCache overviewCache) {
        this.taskMapper = taskMapper;
        this.taskFrameMapper = taskFrameMapper;
        this.frameMapper = frameMapper;
        this.groupMapper = groupMapper;
        this.packageMapper = packageMapper;
        this.submissionMapper = submissionMapper;
        this.submissionFrameMapper = submissionFrameMapper;
        this.submissionErrorMapper = submissionErrorMapper;
        this.objectMapper = objectMapper;
        this.taskProgressService = taskProgressService;
        this.overviewCache = overviewCache;
    }

    @PostConstruct
    void initialize() throws IOException {
        root = Paths.get(storageRoot).toAbsolutePath().normalize();
        Files.createDirectories(root.resolve("temporary"));
    }

    @Transactional
    public SubmissionResponse submit(Long userId, Long taskId, MultipartFile archive) throws IOException {
        if (archive == null || archive.isEmpty() || archive.getOriginalFilename() == null
                || !archive.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            throw new IllegalArgumentException("请上传 ZIP 格式的标注结果包");
        }
        AnnotationTaskRecord task = requireTask(taskId);
        if (task.getAssigneeId() == null || !task.getAssigneeId().equals(userId)) {
            throw new IllegalArgumentException("只能提交自己负责的任务");
        }
        if (task.getStatus() != TaskStatus.ASSIGNED && task.getStatus() != TaskStatus.PENDING_REVIEW && task.getStatus() != TaskStatus.REJECTED) {
            throw new IllegalArgumentException("当前任务不可提交");
        }

        Path temporary = root.resolve("temporary").resolve("submission-" + UUID.randomUUID()).normalize();
        Path uploaded = temporary.resolve("result.zip");
        Path extracted = temporary.resolve("extracted");
        try {
            Files.createDirectories(temporary);
            try (InputStream input = archive.getInputStream()) {
                Files.copy(input, uploaded, StandardCopyOption.REPLACE_EXISTING);
            }
            unzip(uploaded, extracted);

            Map<String, Path> jsonFiles = new LinkedHashMap<String, Path>();
            Map<String, Path> objFiles = new LinkedHashMap<String, Path>();
            collectResults(extracted, jsonFiles, objFiles);

            Map<String, AnnotationTaskFrameRecord> expected = expectedFrames(taskId);
            List<SubmissionIssue> issues = new ArrayList<SubmissionIssue>();
            List<ResultPair> accepted = validatePairs(jsonFiles, objFiles, expected, issues);
            if (accepted.isEmpty() && !issues.isEmpty()) {
                throw new IllegalArgumentException("未匹配到可提交帧：" + describeIssues(issues));
            }
            if (accepted.isEmpty()) {
                throw new IllegalArgumentException("压缩包中没有可接收的标注帧，请检查 OBJ/JSON 配对与帧名");
            }
            if (task.getStatus() == TaskStatus.REJECTED && accepted.size() != expected.size()) {
                throw new IllegalArgumentException("已驳回任务必须重新提交完整数据组");
            }

            Integer previousVersion = submissionMapper.selectMaxVersionByTaskId(taskId);
            int version = (previousVersion == null ? 0 : previousVersion) + 1;
            String archivePath = "submissions/" + taskId + "/" + version + "/result.zip";
            Path finalArchive = resolveStoragePath(archivePath);
            Files.createDirectories(finalArchive.getParent());
            Files.copy(uploaded, finalArchive, StandardCopyOption.REPLACE_EXISTING);

            LocalDateTime now = LocalDateTime.now();
            TaskSubmissionRecord submission = new TaskSubmissionRecord();
            submission.setTaskId(taskId);
            submission.setVersion(version);
            submission.setSubmittedBy(userId);
            submission.setStatus(SubmissionStatus.PENDING_REVIEW);
            submission.setArchiveStoragePath(archivePath);
            submission.setArchiveSha256(sha256(finalArchive));
            submission.setArchiveSizeBytes(Files.size(finalArchive));
            Map<String, Object> manifest = new LinkedHashMap<String, Object>();
            manifest.put("taskId", task.getId());
            manifest.put("version", version);
            manifest.put("acceptedFrameNames", frameNames(accepted));
            manifest.put("rejectedEntryCount", issues.size());
            manifest.put("validatedAt", now.toString());
            submission.setManifestJson(objectMapper.writeValueAsString(manifest));
            submission.setSubmittedAt(now);
            submission.setCreatedAt(now);
            submission.setUpdatedAt(now);
            submissionMapper.insert(submission);

            for (SubmissionIssue issue : issues) {
                insertIssue(submission.getId(), issue, now);
            }
            for (ResultPair pair : accepted) {
                TaskSubmissionFrameRecord submissionFrame = new TaskSubmissionFrameRecord();
                submissionFrame.setSubmissionId(submission.getId());
                submissionFrame.setTaskFrameId(pair.taskFrame.getId());
                submissionFrame.setReviewStatus(SubmissionStatus.PENDING_REVIEW);
                submissionFrame.setCreatedAt(now);
                submissionFrame.setUpdatedAt(now);
                submissionFrameMapper.insert(submissionFrame);

                pair.taskFrame.setStatus("PENDING_REVIEW");
                pair.taskFrame.setCurrentSubmissionFrameId(submissionFrame.getId());
                pair.taskFrame.setSubmittedAt(now);
                pair.taskFrame.setCompletedAt(null);
                taskFrameMapper.updateById(pair.taskFrame);
                copyCurrentResult(task, pair);
            }
            boolean allSubmitted = taskFrameMapper.selectByTaskId(taskId).stream()
                    .allMatch(frame -> "PENDING_REVIEW".equals(frame.getStatus()) || "COMPLETED".equals(frame.getStatus()));
            task.setStatus(allSubmitted ? TaskStatus.PENDING_REVIEW : TaskStatus.ASSIGNED);
            task.setUpdatedAt(now);
            taskMapper.updateById(task);
            taskProgressService.recalculate(taskId);
            overviewCache.invalidateAfterCommit();
            return new SubmissionResponse(submission.getId(), taskId, version, submission.getStatus(), accepted.size(), now);
        } finally {
            deleteTree(temporary);
        }
    }

    private Map<String, AnnotationTaskFrameRecord> expectedFrames(Long taskId) {
        Map<String, AnnotationTaskFrameRecord> result = new LinkedHashMap<String, AnnotationTaskFrameRecord>();
        for (AnnotationTaskFrameRecord taskFrame : taskFrameMapper.selectByTaskId(taskId)) {
            DataFrameRecord frame = frameMapper.selectById(taskFrame.getFrameId());
            if (frame != null) {
                result.put(frame.getFrameName(), taskFrame);
            }
        }
        return result;
    }

    private List<ResultPair> validatePairs(Map<String, Path> jsonFiles, Map<String, Path> objFiles,
                                           Map<String, AnnotationTaskFrameRecord> expected,
                                           List<SubmissionIssue> issues) throws IOException {
        Map<String, Boolean> names = new LinkedHashMap<String, Boolean>();
        for (String name : jsonFiles.keySet()) names.put(name, Boolean.TRUE);
        for (String name : objFiles.keySet()) names.put(name, Boolean.TRUE);
        List<ResultPair> accepted = new ArrayList<ResultPair>();
        for (String frameName : names.keySet()) {
            Path json = jsonFiles.get(frameName);
            Path obj = objFiles.get(frameName);
            if (json == null || obj == null) {
                issues.add(new SubmissionIssue(frameName, "MISSING_PAIR", "每一帧必须同时包含 *_skeleton.obj 和 *_skeleton.json"));
                continue;
            }
            AnnotationTaskFrameRecord taskFrame = expected.get(frameName);
            if (taskFrame == null) {
                issues.add(new SubmissionIssue(frameName, "FRAME_NOT_IN_TASK", "该帧不属于当前任务"));
                continue;
            }
            try {
                validateJson(json, frameName);
                validateSkeletonObj(obj, frameName);
                accepted.add(new ResultPair(frameName, taskFrame, obj, json));
            } catch (IllegalArgumentException ex) {
                issues.add(new SubmissionIssue(frameName, "INVALID_FRAME", ex.getMessage()));
            }
        }
        return accepted;
    }

    private void collectResults(Path extracted, Map<String, Path> jsons, Map<String, Path> objs) throws IOException {
        try (Stream<Path> paths = Files.walk(extracted)) {
            for (Path file : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
                String name = file.getFileName().toString();
                if (name.endsWith("_skeleton.json")) {
                    putUnique(jsons, name.substring(0, name.length() - "_skeleton.json".length()), file);
                } else if (name.endsWith("_skeleton.obj")) {
                    putUnique(objs, name.substring(0, name.length() - "_skeleton.obj".length()), file);
                }
            }
        }
    }

    private void putUnique(Map<String, Path> files, String frameName, Path path) {
        if (files.put(frameName, path) != null) {
            throw new IllegalArgumentException("提交包中存在重复结果帧：" + frameName);
        }
    }

    private void validateJson(Path file, String frameName) throws IOException {
        JsonNode joints = objectMapper.readTree(file.toFile()).path("joints");
        for (int index = 0; index <= 14; index++) {
            JsonNode point = joints.path(String.valueOf(index));
            if (!point.isArray() || point.size() < 3 || !point.get(0).isNumber() || !point.get(1).isNumber()
                    || !point.get(2).isNumber() || !Double.isFinite(point.get(0).asDouble())
                    || !Double.isFinite(point.get(1).asDouble()) || !Double.isFinite(point.get(2).asDouble())) {
                throw new IllegalArgumentException("骨架 JSON 缺少或包含非法关节坐标：" + frameName);
            }
        }
    }

    private void validateSkeletonObj(Path file, String frameName) throws IOException {
        int vertices = 0;
        try (BufferedReader reader = Files.newBufferedReader(file)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("v ")) vertices++;
            }
        }
        if (vertices < 15) {
            throw new IllegalArgumentException("骨架 OBJ 顶点不足 15 个：" + frameName);
        }
    }

    private void unzip(Path source, Path target) throws IOException {
        Files.createDirectories(target);
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(source))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                Path path = target.resolve(entry.getName().replace('\\', '/')).normalize();
                if (!path.startsWith(target)) {
                    throw new IllegalArgumentException("提交包包含越界路径");
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(path);
                } else {
                    Files.createDirectories(path.getParent());
                    Files.copy(zip, path, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (ZipException ex) {
            throw new IllegalArgumentException("无法读取提交 ZIP：" + ex.getMessage());
        }
    }

    private AnnotationTaskRecord requireTask(Long taskId) {
        AnnotationTaskRecord task = taskMapper.selectById(taskId);
        if (task == null) throw new IllegalArgumentException("任务不存在");
        return task;
    }

    private Path resolveStoragePath(String relativePath) {
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root)) throw new IllegalArgumentException("非法存储路径");
        return resolved;
    }

    private void insertIssue(Long submissionId, SubmissionIssue issue, LocalDateTime now) {
        TaskSubmissionErrorRecord error = new TaskSubmissionErrorRecord();
        error.setSubmissionId(submissionId);
        error.setSourceName(issue.sourceName);
        error.setErrorCode(issue.code);
        error.setErrorMessage(issue.message);
        error.setCreatedAt(now);
        submissionErrorMapper.insert(error);
    }

    private List<String> frameNames(List<ResultPair> pairs) {
        List<String> result = new ArrayList<String>();
        for (ResultPair pair : pairs) result.add(pair.frameName);
        return result;
    }

    private String describeIssues(List<SubmissionIssue> issues) {
        StringBuilder result = new StringBuilder();
        for (int index = 0; index < Math.min(3, issues.size()); index++) {
            if (index > 0) result.append("；");
            SubmissionIssue issue = issues.get(index);
            result.append(issue.sourceName).append("：").append(issue.message);
        }
        if (issues.size() > 3) result.append("；其余 ").append(issues.size() - 3).append(" 项已跳过");
        return result.toString();
    }

    private void copyCurrentResult(AnnotationTaskRecord task, ResultPair pair) throws IOException {
        DataGroup group = groupMapper.selectById(task.getGroupId());
        DataPackage dataPackage = packageMapper.selectById(group.getPackageId());
        Path skele = root.resolve("source").resolve(String.valueOf(dataPackage.getId())).resolve(group.getGroupName()).resolve("skele");
        Files.createDirectories(skele);
        Files.copy(pair.obj, skele.resolve(pair.frameName + "_skeleton.obj"), StandardCopyOption.REPLACE_EXISTING);
        Files.copy(pair.json, skele.resolve(pair.frameName + "_skeleton.json"), StandardCopyOption.REPLACE_EXISTING);
    }

    private String sha256(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) >= 0) digest.update(buffer, 0, read);
            StringBuilder value = new StringBuilder();
            for (byte item : digest.digest()) value.append(String.format("%02x", item));
            return value.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void deleteTree(Path target) throws IOException {
        if (target == null || !Files.exists(target)) return;
        try (Stream<Path> paths = Files.walk(target)) {
            for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static class ResultPair {
        private final String frameName;
        private final AnnotationTaskFrameRecord taskFrame;
        private final Path obj;
        private final Path json;
        private ResultPair(String frameName, AnnotationTaskFrameRecord taskFrame, Path obj, Path json) {
            this.frameName = frameName;
            this.taskFrame = taskFrame;
            this.obj = obj;
            this.json = json;
        }
    }

    private static class SubmissionIssue {
        private final String sourceName;
        private final String code;
        private final String message;
        private SubmissionIssue(String sourceName, String code, String message) {
            this.sourceName = sourceName;
            this.code = code;
            this.message = message;
        }
    }
}
