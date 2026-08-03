package com.pointcloud.dto;
import com.pointcloud.domain.SubmissionStatus;
import lombok.Data;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
@Data
public class ReviewRequest {
    @NotNull private SubmissionStatus decision;
    @Size(max = 2000) private String comment;
}
