<template>
  <div class="page-card">
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="spuName" label="商品" min-width="150" />
      <el-table-column prop="skuName" label="SKU" width="110" />
      <el-table-column prop="userNickname" label="用户" width="110" />
      <el-table-column label="评分" width="100">
        <template #default="{ row }">{{ '★'.repeat(row.rating) }}{{ '☆'.repeat(5 - row.rating) }}</template>
      </el-table-column>
      <el-table-column prop="content" label="评价内容" min-width="180" />
      <el-table-column prop="replyContent" label="商家回复" min-width="160" />
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button size="small" @click="openReply(row)">回复</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="replyVisible" title="回复评价" width="440px">
      <el-input v-model="replyContent" type="textarea" :rows="3" placeholder="输入回复内容" />
      <template #footer>
        <el-button @click="replyVisible = false">取消</el-button>
        <el-button type="primary" @click="submitReply">提交回复</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface ReviewRow {
  id: number
  spuName: string
  skuName: string
  userNickname: string
  rating: number
  content: string
  replyContent: string | null
  createdAt: string
}

const list = ref<ReviewRow[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const replyVisible = ref(false)
const replyTarget = ref<ReviewRow | null>(null)
const replyContent = ref('')

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<ReviewRow>>('/merchant/reviews', { params: { page: page.value, pageSize: 10 } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function openReply(row: ReviewRow) {
  replyTarget.value = row
  replyContent.value = row.replyContent ?? ''
  replyVisible.value = true
}

async function submitReply() {
  if (!replyTarget.value) return
  try {
    await http.post(`/merchant/reviews/${replyTarget.value.id}/reply`, { content: replyContent.value })
    ElMessage.success('回复成功')
    replyVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '回复失败')
  }
}

onMounted(load)
</script>
