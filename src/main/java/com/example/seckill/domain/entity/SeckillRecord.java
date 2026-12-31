package com.example.seckill.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("seckill_record")
public class SeckillRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long activityId;
    private Long skuId;
    private String userId;
    private String orderNo;
    private Integer status;
    private String messageId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
