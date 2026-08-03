package com.pointcloud.service;

import com.pointcloud.domain.TaskStatus;
import com.pointcloud.entity.AnnotationTaskFrameRecord;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.entity.DataFrameRecord;
import com.pointcloud.entity.DataGroup;
import com.pointcloud.entity.DataPackage;
import com.pointcloud.mapper.AnnotationTaskFrameMapper;
import com.pointcloud.mapper.DataFrameMapper;
import com.pointcloud.mapper.DataGroupMapper;
import com.pointcloud.mapper.DataPackageMapper;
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
import java.util.zip.ZipOutputStream;

@Service
public class DataPackageTaskDownloadService {
    private final DataPackageTaskService taskService;
    private final AnnotationTaskFrameMapper taskFrameMapper;
    private final DataFrameMapper frameMapper;
    private final DataGroupMapper groupMapper;
    private final DataPackageMapper packageMapper;
    @Value("${app.storage.root}") private String storageRoot;
    private Path rootPath;

    public DataPackageTaskDownloadService(DataPackageTaskService taskService, AnnotationTaskFrameMapper taskFrameMapper,
                                          DataFrameMapper frameMapper, DataGroupMapper groupMapper, DataPackageMapper packageMapper) {
        this.taskService = taskService; this.taskFrameMapper = taskFrameMapper; this.frameMapper = frameMapper;
        this.groupMapper = groupMapper; this.packageMapper = packageMapper;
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
        if (!Files.isDirectory(skele)) throw new IOException("提交结果文件不存在");
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", attachmentName(dataPackage.getPackageName() + "-" + group.getGroupName() + "-skele.zip"));
        try (ZipOutputStream zip = new ZipOutputStream(response.getOutputStream()); java.util.stream.Stream<Path> paths = Files.walk(skele)) {
            for (Path item : (Iterable<Path>) paths.filter(Files::isRegularFile)::iterator) {
                zip.putNextEntry(new ZipEntry(dataPackage.getPackageName() + "/" + group.getGroupName() + "/skele/" + skele.relativize(item).toString().replace('\\', '/')));
                Files.copy(item, zip); zip.closeEntry();
            }
        }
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
