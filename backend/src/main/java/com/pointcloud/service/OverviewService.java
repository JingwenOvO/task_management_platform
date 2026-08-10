package com.pointcloud.service;
import com.pointcloud.dto.OverviewQueryRows;
import com.pointcloud.dto.OverviewResponse;
import com.pointcloud.mapper.OverviewMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.stream.Collectors;
@Service public class OverviewService {
 private final OverviewMapper mapper; private final OverviewSnapshotCache cache;
 public OverviewService(OverviewMapper mapper, OverviewSnapshotCache cache){this.mapper=mapper;this.cache=cache;}
 @Transactional(readOnly=true) public OverviewResponse getOverview(){
  return cache.get(this::loadOverview);
 }
 private OverviewResponse loadOverview(){
  OverviewQueryRows.Global g=mapper.global(); long pendingWork=g.getTotalFrameCount()-g.getCompletedFrameCount()-g.getPendingReviewFrameCount();
  List<OverviewResponse.PackageRisk> packages=mapper.packageRisks().stream().map(v->new OverviewResponse.PackageRisk(v.getPackageId(),v.getPackageName(),v.getTotalFrameCount(),v.getPendingWorkFrameCount(),v.getSubmittedFrameCount(),v.getCompletedFrameCount(),v.getPendingReviewGroupCount(),v.getUnderReviewGroupCount())).collect(Collectors.toList());
  List<OverviewResponse.PersonRank> persons=mapper.personRanks().stream().map(v->{long total=v.getApprovedGroupCount()+v.getRejectedGroupCount(); return new OverviewResponse.PersonRank(v.getUserId(),v.getDisplayName(),v.getUsername(),v.getCompletedFrameCount(),v.getApprovedGroupCount(),v.getPendingWorkFrameCount(),v.getRejectedGroupCount(),total==0?null:Math.round(v.getApprovedGroupCount()*100.0/total));}).collect(Collectors.toList());
  OverviewQueryRows.Training training=mapper.training(); List<OverviewResponse.Person> pending=mapper.pendingTrainingUsers().stream().map(v->new OverviewResponse.Person(v.getUserId(),v.getDisplayName(),v.getUsername())).collect(Collectors.toList());
  List<OverviewResponse.Activity> activities=mapper.activities().stream().map(v->new OverviewResponse.Activity(v.getOccurredAt(),v.getAction(),v.getPackageName(),v.getGroupName(),v.getDisplayName(),v.getComment())).collect(Collectors.toList());
  return new OverviewResponse(new OverviewResponse.Global(g.getPackageCount(),g.getGroupCount(),g.getTotalFrameCount(),g.getCompletedFrameCount(),pendingWork,g.getPendingReviewFrameCount(),g.getRejectedFrameCount()),packages,persons,new OverviewResponse.Training(training.getQualifiedCount(),training.getPendingCount(),pending),new OverviewResponse.Audit(mapper.pendingReviewGroups(),mapper.underReviewGroups()),activities);
 }
}
