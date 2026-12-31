package com.example.seckill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.seckill.domain.entity.SeckillSku;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SeckillSkuMapper extends BaseMapper<SeckillSku> {

    /**
     * 数据库层防超卖最后一道防线：条件更新 stock >= quantity，天然线程安全
     */
    @Update("UPDATE seckill_sku SET stock = stock - #{quantity}, version = version + 1, update_time = CURRENT_TIMESTAMP "
            + "WHERE id = #{skuId} AND stock >= #{quantity}")
    int deductStock(@Param("skuId") Long skuId, @Param("quantity") int quantity);

    /**
     * 超时关单回补库存，带总库存上限约束
     */
    @Update("UPDATE seckill_sku SET stock = LEAST(total_stock, stock + #{quantity}), version = version + 1, "
            + "update_time = CURRENT_TIMESTAMP WHERE id = #{skuId}")
    int restoreStock(@Param("skuId") Long skuId, @Param("quantity") int quantity);
}
