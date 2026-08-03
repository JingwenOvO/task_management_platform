package com.pointcloud.dto;
import lombok.AllArgsConstructor;
import lombok.Data;
import java.util.List;
@Data @AllArgsConstructor public class PageResponse<T> {
    private List<T> records; private long total; private int page; private int pageSize; private int totalPages;
    public static <T> PageResponse<T> of(List<T> values, long total, int page, int pageSize) { return new PageResponse<T>(values,total,page,pageSize,(int)Math.ceil(total/(double)pageSize)); }
}
