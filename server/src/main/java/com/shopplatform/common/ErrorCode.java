package com.shopplatform.common;

public enum ErrorCode {
    VALIDATION_ERROR(400, "参数校验失败"),
    UNAUTHORIZED(401, "未登录或登录已过期"),
    FORBIDDEN(403, "无权限访问"),
    NOT_FOUND(404, "资源不存在"),
    CONFLICT(409, "数据冲突"),
    STOCK_INSUFFICIENT(409, "库存不足"),
    ORDER_STATUS_INVALID(409, "订单状态不允许该操作"),
    COUPON_INVALID(409, "优惠券不可用"),
    COUPON_SOLD_OUT(409, "优惠券已领完"),
    COUPON_LIMIT(409, "超过每人限领数量"),
    BALANCE_INSUFFICIENT(409, "余额不足"),
    PAYMENT_CHANNEL_INVALID(400, "支付渠道无效"),
    SECKILL_SOLD_OUT(409, "秒杀商品已售罄"),
    SECKILL_LIMIT(409, "超过秒杀限购数量"),
    AFTER_SALE_NOT_ALLOWED(409, "当前订单不允许申请售后"),
    AFTER_SALE_STATUS_INVALID(409, "售后状态不允许该操作"),
    MERCHANT_ALREADY_EXISTS(409, "已存在商家"),
    MERCHANT_STATUS_INVALID(409, "商家状态不允许该操作"),
    WITHDRAW_BALANCE_INSUFFICIENT(409, "可提现余额不足"),
    STOCKTAKE_INCOMPLETE(422, "盘点单存在未录入实盘数量的商品"),
    NO_DEFAULT_WAREHOUSE(409, "商家未设置默认仓库"),
    SMS_TOO_FREQUENT(429, "验证码发送过于频繁"),
    LOGIN_LOCKED(429, "登录失败次数过多，请稍后再试"),
    INTERNAL_ERROR(500, "系统内部错误");

    private final int httpStatus;
    private final String defaultMessage;

    ErrorCode(int httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}
