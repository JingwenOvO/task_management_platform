package com.pointcloud.dto;

import lombok.Data;

/**
 * 统一响应结果封装
 * <p>
 * 所有接口返回统一格式：
 * { "code": 200, "message": "success", "data": {...} }
 */
@Data
public class Result<T> {

    /** 状态码：200成功，500失败 */
    private Integer code;

    /** 提示信息 */
    private String message;

    /** 业务数据 */
    private T data;

    /** 成功响应 */
    public static <T> Result<T> success(T data) {
        Result<T> r = new Result<>();
        r.setCode(200);
        r.setMessage("success");
        r.setData(data);
        return r;
    }

    /** 失败响应 */
    public static <T> Result<T> error(String message) {
        return failure(500, message);
    }

    /** 指定业务状态码的失败响应 */
    public static <T> Result<T> failure(Integer code, String message) {
        Result<T> r = new Result<>();
        r.setCode(code);
        r.setMessage(message);
        r.setData(null);
        return r;
    }
}
