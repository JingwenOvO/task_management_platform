package com.pointcloud;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 点云数据全周期管理平台 - 后端启动类
 * <p>
 * 运行此类的 main 方法即可启动后端服务，默认端口 8080，基础路径 /api。
 * 所有 REST 接口路径前缀为：http://localhost:8080/api
 */
@SpringBootApplication
@MapperScan("com.pointcloud.mapper")
public class PointCloudApplication {

    public static void main(String[] args) {
        SpringApplication.run(PointCloudApplication.class, args);
        System.out.println("========================================");
        System.out.println("  点云数据全周期管理平台后端已启动");
        System.out.println("  接口地址: http://localhost:8080/api");
        System.out.println("========================================");
    }
}
