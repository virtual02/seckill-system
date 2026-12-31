package com.example.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.seckill.domain.entity.SeckillRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface SeckillRecordMapper extends BaseMapper<SeckillRecord> {

    /**
     * CAS 标记流水已处理，保证消息重复消费时幂等
     */
    @Update("UPDATE seckill_record SET status = 1, update_time = CURRENT_TIMESTAMP "
            + "WHERE activity_id = #{activityId} AND sku_id = #{skuId} AND user_id = #{userId} AND status = 0")
    int markProcessed(@Param("activityId") Long activityId, @Param("skuId") Long skuId, @Param("userId") String userId);

    @Select("SELECT * FROM seckill_record WHERE status = 0 ORDER BY create_time ASC LIMIT #{limit}")
    List<SeckillRecord> selectPendingRecords(@Param("limit") int limit);
}
