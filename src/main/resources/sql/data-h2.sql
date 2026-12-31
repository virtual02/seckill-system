-- H2 动态时间种子数据，保证任何时候启动都处于「进行中」状态
INSERT INTO seckill_activity (id, activity_name, start_time, end_time, status, description)
VALUES (1, '年终超级秒杀场', DATEADD('HOUR', -1, CURRENT_TIMESTAMP), DATEADD('DAY', 7, CURRENT_TIMESTAMP), 1, '限量尖货，先到先得，每人限购 1 件');

INSERT INTO seckill_sku (id, activity_id, sku_code, sku_name, price, original_price, total_stock, stock, version)
VALUES
(1, 1, 'IPHONE-PRO-256', '旗舰手机 256G',    4999.00, 6999.00, 100, 100, 0),
(2, 1, 'HEADPHONE-PRO',  '降噪无线耳机 Pro',  899.00, 1499.00, 200, 200, 0),
(3, 1, 'SMART-WATCH-S3', '智能运动手表 S3',   599.00,  999.00,  50,  50, 0);
