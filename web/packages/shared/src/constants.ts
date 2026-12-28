export const ORDER_STATUS: Record<string, string> = {
  PENDING_PAY: '待支付',
  PAID: '待发货',
  SHIPPED: '已发货',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  REFUNDED: '已退款'
}

export const AFTER_SALE_STATUS: Record<string, string> = {
  APPLYING: '待处理',
  RETURNING: '退货中',
  REFUNDED: '已退款',
  REJECTED: '已拒绝',
  CANCELLED: '已撤销'
}

export const AFTER_SALE_TYPE: Record<string, string> = {
  REFUND_ONLY: '仅退款',
  RETURN_REFUND: '退货退款'
}

export const MERCHANT_STATUS: Record<string, string> = {
  PENDING: '待审核',
  APPROVED: '正常营业',
  REJECTED: '已拒绝',
  FROZEN: '已冻结'
}

export const PURCHASE_STATUS: Record<string, string> = {
  DRAFT: '草稿',
  SUBMITTED: '已提交',
  APPROVED: '已审批',
  PARTIAL_RECEIVED: '部分收货',
  RECEIVED: '已入库',
  CANCELLED: '已取消'
}

export const PAYMENT_STATUS: Record<string, string> = {
  PENDING: '待支付',
  SUCCESS: '支付成功',
  FAILED: '支付失败',
  CLOSED: '已关闭'
}

export const SETTLEMENT_STATUS: Record<string, string> = {
  PENDING: '待确认',
  CONFIRMED: '已确认',
  PAID: '已打款'
}

export const WITHDRAWAL_STATUS: Record<string, string> = {
  APPLYING: '审核中',
  PAID: '已打款',
  REJECTED: '已拒绝'
}

export const SECKILL_STATUS: Record<string, string> = {
  PENDING: '待审核',
  APPROVED: '已通过',
  REJECTED: '已拒绝',
  STOPPED: '已停止'
}

export const COUPON_TYPE: Record<string, string> = {
  FIXED: '满减券',
  DISCOUNT: '折扣券'
}

export const USER_COUPON_STATUS: Record<string, string> = {
  UNUSED: '未使用',
  LOCKED: '已锁定',
  USED: '已使用',
  EXPIRED: '已过期'
}

export const STOCK_MOVEMENT_TYPE: Record<string, string> = {
  PURCHASE_IN: '采购入库',
  SALE_OUT: '销售出库',
  RETURN_IN: '退货入库',
  STOCKTAKE_PROFIT: '盘盈',
  STOCKTAKE_LOSS: '盘亏',
  OTHER_IN: '其他入库',
  OTHER_OUT: '其他出库',
  TRANSFER_IN: '调拨入库',
  TRANSFER_OUT: '调拨出库'
}

export const WALLET_TXN_TYPE: Record<string, string> = {
  RECHARGE: '充值',
  PAY: '支付',
  REFUND: '退款',
  INCOME: '结算收入',
  WITHDRAW_FREEZE: '提现冻结',
  WITHDRAW_REJECT: '提现退回'
}

export const LEDGER_TYPE: Record<string, string> = {
  SALE_INCOME: '销售收入',
  COMMISSION: '平台佣金',
  REFUND_DEDUCT: '退款扣减'
}

export const STAFF_ROLE: Record<string, string> = {
  OWNER: '店主',
  OPERATOR: '运营',
  WAREHOUSE: '仓管',
  PURCHASER: '采购',
  FINANCE: '财务'
}

export const DEPT: Record<string, string> = {
  MERCHANT: '商家运营',
  ERP: 'ERP 仓储'
}
