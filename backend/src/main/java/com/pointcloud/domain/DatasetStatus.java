package com.pointcloud.domain;

/** 原始数据包的接收与解析状态。 */
public enum DatasetStatus {
    UPLOADING,
    PARSING,
    READY,
    FAILED
}
