export interface StaffInfo {
  merchantId: number
  merchantName: string
  status: string
  openStatus: string
  dept: 'MERCHANT' | 'ERP'
  staffRole: 'OWNER' | 'OPERATOR' | 'WAREHOUSE' | 'PURCHASER' | 'FINANCE'
  staffStatus: string
}

export interface Profile {
  accountId: number
  loginName: string
  nickname: string
  avatarUrl: string | null
  adminLevel: 'SUPER' | 'NORMAL' | null
  merchantStatus?: 'PENDING' | 'APPROVED' | 'REJECTED' | 'FROZEN' | null
  staff: StaffInfo | null
}

export interface TokenResponse {
  accessToken: string
  refreshToken: string
  profile: Profile
}

export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  pageSize: number
}

export interface CategoryNode {
  id: number
  parentId: number | null
  name: string
  level: number
  sort: number
  iconUrl: string | null
  status: string
  children?: CategoryNode[]
}

export interface SkuItem {
  id?: number
  spuId?: number
  skuCode: string
  name: string
  specs: Record<string, string>
  price: string | number
  status?: string
  imageUrl?: string | null
  warnStock?: number
  availableStock?: number
}

export interface SpecDefItem {
  name: string
  values: string[]
}

export interface SpuItem {
  id: number
  merchantId?: number
  categoryId?: number
  categoryName?: string
  name: string
  subtitle?: string
  mainImage?: string | null
  images?: string[]
  description?: string
  attrs?: Record<string, unknown>
  specDef?: SpecDefItem[]
  status: string
  salesCount?: number
  minPrice?: string
  maxPrice?: string
  skuCount?: number
  totalStock?: number
  defaultStock?: number
  availableStock?: number
  shopName?: string
  createdAt?: string
  skus?: SkuItem[]
}

export interface AddressItem {
  id: number
  receiver: string
  phone: string
  province: string
  city: string
  district: string
  detail: string
  isDefault: boolean
}

export interface CartItem {
  id: number
  skuId: number
  quantity: number
  checked: boolean
  spuId: number
  spuName: string
  skuName: string
  skuSpecs?: Record<string, string>
  skuImage?: string | null
  price: string
  availableStock: number
  merchantId: number
  shopName: string
  spuStatus: string
  skuStatus: string
  merchantStatus: string
  openStatus: string
  categoryStatus?: string
  parentCategoryStatus?: string
}

export interface OrderItem {
  id: number
  orderId: number
  spuId: number
  skuId: number
  spuName: string
  skuName: string
  skuSpecs?: Record<string, string>
  skuImage?: string | null
  unitPrice: string
  quantity: number
  itemAmount: string
  discountAmount: string
  payAmount: string
  refundedAmount: string
  seckillActivityId?: number | null
  reviewed: boolean
  canAfterSale?: boolean
  canReview?: boolean
}

export interface OrderStatusLog {
  id: number
  fromStatus: string | null
  toStatus: string
  operatorType: string
  operatorId: number | null
  remark: string | null
  createdAt: string
}

export interface ShipmentInfo {
  id: number
  orderNo: string
  logisticsCompanyCode: string
  logisticsCompanyName: string
  trackingNo: string
  shippedAt: string
}

export interface AfterSaleBrief {
  id: number
  afterSaleNo: string
  orderItemId: number
  type: string
  status: string
  refundAmount: string
  createdAt: string
}

export interface OrderDetail {
  id: number
  orderNo: string
  userId: number
  merchantId: number
  shopName?: string
  buyerNickname?: string
  buyerLoginName?: string
  status: string
  itemAmount: string
  promotionId: number | null
  promotionReduce: string
  userCouponId: number | null
  couponDiscount: string
  discountAmount: string
  payAmount: string
  paidAmount: string
  refundAmount: string
  receiverName: string
  receiverPhone: string
  receiverProvince: string
  receiverCity: string
  receiverDistrict: string
  receiverDetail: string
  userRemark?: string | null
  payTime?: string | null
  shipTime?: string | null
  receiveTime?: string | null
  completeTime?: string | null
  cancelTime?: string | null
  cancelReason?: string | null
  createdAt: string
  payExpireAt?: string
  items?: OrderItem[]
  statusLogs?: OrderStatusLog[]
  shipment?: ShipmentInfo | null
  afterSales?: AfterSaleBrief[]
  canCancel?: boolean
  canPay?: boolean
  canConfirm?: boolean
  canApplyAfterSale?: boolean
}
