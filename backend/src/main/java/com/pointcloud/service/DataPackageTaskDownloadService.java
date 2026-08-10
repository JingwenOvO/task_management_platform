package com.pointcloud.service;

import com.pointcloud.domain.TaskStatus;
import com.pointcloud.entity.AnnotationTaskFrameRecord;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.entity.DataFrameRecord;
import com.pointcloud.entity.DataGroup;
import com.pointcloud.entity.DataPackage;
import com.pointcloud.entity.TaskSubmissionRecord;
import com.pointcloud.mapper.AnnotationTaskFrameMapper;
import com.pointcloud.mapper.DataFrameMapper;
import com.pointcloud.mapper.DataGroupMapper;
import com.pointcloud.mapper.DataPackageMapper;
import com.pointcloud.mapper.TaskSubmissionMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

@Service
public class DataPackageTaskDownloadService {
    private final DataPackageTaskService taskService;
    private final AnnotationTaskFrameMapper taskFrameMapper;
    private final DataFrameMapper frameMapper;
    private final DataGroupMapper groupMapper;
    private final DataPackageMapper packageMapper;
    private final TaskSubmissionMapper submissionMapper;
    @Value("${app.storage.root}") private String storageRoot;
    private Path rootPath;

    public DataPackageTaskDownloadService(DataPackageTaskService taskService, AnnotationTaskFrameMapper taskFrameMapper,
                                          DataFrameMapper frameMapper, DataGroupMapper groupMapper, DataPackageMapper packageMapper,
                                          TaskSubmissionMapper submissionMapper) {
        this.taskService = taskService; this.taskFrameMapper = taskFrameMapper; this.frameMapper = frameMapper;
        this.groupMapper = groupMapper; this.packageMapper = packageMapper; this.submissionMapper = submissionMapper;
    }

    @PostConstruct void initialize() { rootPath = Paths.get(storageRoot).toAbsolutePath().normalize(); }

    public void download(Long requesterId, Long taskId, HttpServletResponse response) throws IOException {
        AnnotationTaskRecord task = requireDownloadableTask(requesterId, taskId);
        DataGroup group = groupMapper.selectById(task.getGroupId());
        DataPackage dataPackage = packageMapper.selectById(group.getPackageId());
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", attachmentName(dataPackage.getPackageName() + "-" + group.getGroupName() + ".zip"));
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream())) {
            writeTaskFrames(zip, taskFrameMapper.selectByTaskId(taskId), dataPackage, group, "human");
        }
    }

    public void downloadAll(Long requesterId, HttpServletResponse response) throws IOException {
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename=all-tasks.zip");
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream())) {
            for (com.pointcloud.dto.DataPackageTaskResponse item : taskService.listMyTasks(requesterId, null)) {
                if (item.getStatus() != TaskStatus.ASSIGNED && item.getStatus() != TaskStatus.REJECTED) continue;
                AnnotationTaskRecord task = taskService.getTaskRecord(item.getId());
                DataGroup group = groupMapper.selectById(task.getGroupId());
                DataPackage dataPackage = packageMapper.selectById(group.getPackageId());
                writeTaskFrames(zip, taskFrameMapper.selectByTaskId(task.getId()), dataPackage, group, "human");
            }
        }
    }

    public void downloadSubmissionResults(Long taskId, HttpServletResponse response) throws IOException {
        AnnotationTaskRecord task = taskService.getTaskRecord(taskId);
        if (task.getStatus() != TaskStatus.PENDING_REVIEW && task.getStatus() != TaskStatus.UNDER_REVIEW) throw new IllegalArgumentException("只有待审核任务可以开始审核");
        DataGroup group = groupMapper.selectById(task.getGroupId());
        DataPackage dataPackage = packageMapper.selectById(group.getPackageId());
        Path skele = rootPath.resolve("source").resolve(String.valueOf(dataPackage.getId())).resolve(group.getGroupName()).resolve("skele");
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", attachmentName(dataPackage.getPackageName() + "-" + group.getGroupName() + "-skele.zip"));
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream())) {
            String entryPrefix = dataPackage.getPackageName() + "/" + group.getGroupName() + "/skele/";
            if (containsFiles(skele)) writeSkeleDirectory(zip, skele, entryPrefix);
            else writeLatestSubmissionArchive(zip, taskId, entryPrefix);
        }
    }

    private boolean containsFiles(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) return false;
        try (java.util.stream.Stream<Path> paths = Files.walk(directory)) {
            return paths.anyMatch(Files::isRegularFile);
        }
    }

    private void writeSkeleDirectory(ZipOutputStream zip, Path skele, String entryPrefix) throws IOException {
        try (java.util.stream.Stream<Path> paths = Files.walk(skele)) {
            for (Path item : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
                zip.putNextEntry(new ZipEntry(entryPrefix + skele.relativize(item).toString().replace('\\', '/')));
                Files.copy(item, zip);
                zip.closeEntry();
            }
        }
    }

    private void writeLatestSubmissionArchive(ZipOutputStream zip, Long taskId, String entryPrefix) throws IOException {
        if (submissionMapper == null) throw new IOException("提交结果文件不存在");
        List<TaskSubmissionRecord> submissions = submissionMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TaskSubmissionRecord>()
                .eq(TaskSubmissionRecord::getTaskId, taskId).orderByDesc(TaskSubmissionRecord::getVersion).last("LIMIT 1"));
        if (submissions.isEmpty()) throw new IOException("提交结果文件不存在");
        Path archive = rootPath.resolve(submissions.get(0).getArchiveStoragePath()).normalize();
        if (!archive.startsWith(rootPath) || !Files.isRegularFile(archive)) throw new IOException("最新提交归档不存在");

        int copied = 0;
        try (ZipInputStream input = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry source;
            while ((source = input.getNextEntry()) != null) {
                if (source.isDirectory()) continue;
                String name = source.getName().replace('\\', '/');
                String filename = name.substring(name.lastIndexOf('/') + 1);
                if (!filename.endsWith("_skeleton.obj") && !filename.endsWith("_skeleton.json")) continue;
                zip.putNextEntry(new ZipEntry(entryPrefix + filename));
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) >= 0) zip.write(buffer, 0, read);
                zip.closeEntry();
                copied++;
            }
        }
        if (copied == 0) throw new IOException("最新提交归档中没有骨架结果文件");
    }

    private AnnotationTaskRecord requireDownloadableTask(Long userId, Long taskId) {
        AnnotationTaskRecord task = taskService.getTaskRecord(taskId);
        if (!userId.equals(task.getAssigneeId())) throw new IllegalArgumentException("只能下载分配给自己的任务");
        if (task.getStatus() != TaskStatus.ASSIGNED && task.getStatus() != TaskStatus.REJECTED) throw new IllegalArgumentException("当前任务不可下载");
        return task;
    }

    private void writeTaskFrames(ZipOutputStream zip, List<AnnotationTaskFrameRecord> taskFrames, DataPackage dataPackage, DataGroup group, String folder) throws IOException {
        for (AnnotationTaskFrameRecord taskFrame : taskFrames) {
            DataFrameRecord frame = frameMapper.selectById(taskFrame.getFrameId());
            Path source = rootPath.resolve(frame.getStoragePath()).normalize();
            if (!source.startsWith(rootPath) || !Files.isRegularFile(source)) throw new IOException("原始点云文件缺失：" + frame.getFrameName());
            zip.putNextEntry(new ZipEntry(dataPackage.getPackageName() + "/" + group.getGroupName() + "/" + folder + "/" + frame.getSourceFilename()));
            Files.copy(source, zip); zip.closeEntry();
        }
    }

    private String attachmentName(String filename) throws java.io.UnsupportedEncodingException {
        return "attachment; filename*=UTF-8''" + URLEncoder.encode(filename, "UTF-8").replace("+", "%20");
    }
}
