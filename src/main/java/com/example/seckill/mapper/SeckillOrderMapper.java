package com.example.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.seckill.domain.entity.SeckillOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface SeckillOrderMapper extends BaseMapper<SeckillOrder> {

    /**
     * 超时关单状态机 CAS：仅待支付订单可被关闭
     */
    @Update("UPDATE seckill_order SET status = #{targetStatus}, expire_time = CURRENT_TIMESTAMP "
            + "WHERE order_no = #{orderNo} AND status = 0")
    int closeOrderIfPending(@Param("orderNo") String orderNo, @Param("targetStatus") int targetStatus);

    @Update("UPDATE seckill_order SET status = 1, pay_time = CURRENT_TIMESTAMP "
            + "WHERE order_no = #{orderNo} AND status = 0")
    int payOrder(@Param("orderNo") String orderNo);

    @Select("SELECT * FROM seckill_order WHERE status = 0 AND expire_time <= CURRENT_TIMESTAMP "
            + "ORDER BY expire_time ASC LIMIT #{limit}")
    List<SeckillOrder> selectExpiredOrders(@Param("limit") int limit);
}
