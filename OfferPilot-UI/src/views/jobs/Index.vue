<script setup lang="ts">
import { ref, onMounted, computed } from 'vue';
import { useRoute } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, Document, Upload, Location, Briefcase, CollectionTag, Edit, Delete } from '@element-plus/icons-vue';
import { parseJob, addJob, listJobs, deleteJob, updateJobStatus, generateRevisions, applyRevisions } from '../../api/jobs';
import { listResumes } from '../../api/resume';

const route = useRoute();
const listLoading = ref(true);
const jobList = ref<any[]>([]);
const selectedJob = ref<any>(null);
const stageFilter = ref<string>('ALL');

const stageOptions = [
  { value: 'PENDING', label: '待投递', tagType: 'info' },
  { value: 'APPLIED', label: '已投递', tagType: 'primary' },
  { value: 'WRITTEN_TEST', label: '笔试/测评', tagType: 'warning' },
  { value: 'INTERVIEWING', label: '面试中', tagType: 'warning' },
  { value: 'OFFER', label: '已拿 Offer', tagType: 'success' },
  { value: 'REJECTED', label: '已结束', tagType: 'danger' }
] as const;

const getStageMeta = (status?: string) => {
  return stageOptions.find(s => s.value === status) || stageOptions[0];
};

const filteredJobList = computed(() => {
  if (stageFilter.value === 'ALL') return jobList.value;
  return jobList.value.filter(j => (j.applicationStatus || 'PENDING') === stageFilter.value);
});

// 导入弹窗相关
const showImportDialog = ref(false);
const importStep = ref(1); // 1: 输入/上传, 2: 预览确认
const activeTab = ref('text');
const loading = ref(false);
const jobName = ref('');
const jdText = ref('');
const jobUrl = ref('');
const extractedRawJd = ref('');
const parsedResult = ref<any>(null);
const rawParsedContent = ref<string>('');

// 编辑弹窗相关
const showEditDialog = ref(false);
const editForm = ref<any>({});
const editing = ref(false);

// AI匹配报告相关
const showMatchDialog = ref(false);
const matchLoading = ref(false);
const applying = ref(false);
const userResumes = ref<any[]>([]);
const selectedResumeId = ref<number | null>(null);
const matchReport = ref<any>(null);
const revisedJsonStr = ref<string>('');

// 详情页实时简历技能命中率对照
const compareResumeList = ref<Array<{ id: number; title: string; parsedText: string; skills: string[] }>>([]);
const compareResumeId = ref<number | null>(null);

const loadCompareResumes = async (preferResumeId?: number) => {
  try {
    const res: any = await listResumes();
    if (!Array.isArray(res)) return;
    compareResumeList.value = res.map((r: any) => {
      let parsed: any = {};
      try {
        parsed = typeof r.parsedContent === 'string' ? JSON.parse(r.parsedContent || '{}') : (r.parsedContent || {});
      } catch {
        parsed = {};
      }
      const skills = Array.isArray(parsed['技能栈']) ? parsed['技能栈'].map((s: any) => String(s)) : [];
      const fullText = JSON.stringify(parsed).toLowerCase().replace(/\s+/g, '');
      return {
        id: r.id,
        title: r.title,
        parsedText: fullText,
        skills
      };
    });
    if (preferResumeId && compareResumeList.value.some(r => r.id === preferResumeId)) {
      compareResumeId.value = preferResumeId;
    } else if (!compareResumeId.value || !compareResumeList.value.some(r => r.id === compareResumeId.value)) {
      compareResumeId.value = compareResumeList.value[0]?.id ?? null;
    }
  } catch {
    // ignore silent compare load error
  }
};

const skillHitAnalysis = computed(() => {
  if (!selectedJob.value) return null;
  const core: string[] = Array.isArray(selectedJob.value.parsed?.['核心技能'])
    ? selectedJob.value.parsed['核心技能'].map((s: any) => String(s).trim()).filter(Boolean)
    : [];
  const implicit: string[] = Array.isArray(selectedJob.value.parsed?.['隐性要求'])
    ? selectedJob.value.parsed['隐性要求'].map((s: any) => String(s).trim()).filter(Boolean)
    : [];
  const allTargets = [
    ...core.map(name => ({ name, kind: 'core' as const })),
    ...implicit.map(name => ({ name, kind: 'bonus' as const }))
  ];
  if (allTargets.length === 0) return null;

  const targetResume = compareResumeList.value.find(r => r.id === compareResumeId.value);
  if (!targetResume) {
    return {
      hasResume: false,
      hitRate: 0,
      matched: [] as typeof allTargets,
      missing: allTargets,
      total: allTargets.length
    };
  }

  const matched: typeof allTargets = [];
  const missing: typeof allTargets = [];
  for (const item of allTargets) {
    const norm = item.name.toLowerCase().replace(/\s+/g, '');
    const isHit =
      norm.length > 0 &&
      (targetResume.parsedText.includes(norm) ||
        targetResume.skills.some(rs => {
          const rNorm = rs.toLowerCase().replace(/\s+/g, '');
          return rNorm.length >= 2 && (rNorm.includes(norm) || norm.includes(rNorm));
        }));
    if (isHit) matched.push(item);
    else missing.push(item);
  }
  const hitRate = Math.round((matched.length / allTargets.length) * 100);
  return {
    hasResume: true,
    hitRate,
    matched,
    missing,
    total: allTargets.length
  };
});

// 加载历史岗位
const fetchJobs = async () => {
  listLoading.value = true;
  try {
    const res: any = await listJobs();
    jobList.value = res.map((item: any) => {
      let parsed = {};
      try {
        parsed = JSON.parse(item.parsedJd || '{}');
      } catch (err) {
        parsed = { "职位描述": item.parsedJd };
      }
      return {
        id: item.id,
        jobName: item.jobName,
        createTime: item.createdAt,
        parsed,
        rawContent: item.rawContent,
        applicationStatus: item.applicationStatus || 'PENDING'
      };
    });
    
    // 如果有选中的岗位，尝试保持选中状态
    const targetId = route.query.id ? Number(route.query.id) : null;
    if (targetId) {
      const match = jobList.value.find(j => j.id === targetId);
      if (match) selectedJob.value = match;
    } else if (selectedJob.value) {
      const found = jobList.value.find(j => j.id === selectedJob.value.id);
      if (found) {
        selectedJob.value = found;
      } else if (jobList.value.length > 0) {
        selectedJob.value = jobList.value[0];
      }
    } else if (jobList.value.length > 0) {
      selectedJob.value = jobList.value[0];
    }
  } catch (e: any) {
    ElMessage.error('加载岗位列表失败');
  } finally {
    listLoading.value = false;
  }
};

onMounted(() => {
  fetchJobs();
  loadCompareResumes();
  if (route.query.import === 'true') {
    showImportDialog.value = true;
  }
});

const selectJob = (job: any) => {
  selectedJob.value = job;
};

// 解析返回处理
const handleParseSuccess = (res: any) => {
  try {
    const obj = typeof res === 'string' ? JSON.parse(res) : { ...res };
    if (obj && typeof obj._rawContent === 'string') {
      extractedRawJd.value = obj._rawContent;
      delete obj._rawContent;
    } else {
      extractedRawJd.value = jdText.value;
    }
    rawParsedContent.value = JSON.stringify(obj);
    parsedResult.value = obj;
    if (!parsedResult.value['岗位名称'] && jobName.value) {
      parsedResult.value['岗位名称'] = jobName.value;
    }
    importStep.value = 2; // 进入预览步骤
    ElMessage.success('JD 解析成功！');
  } catch (e) {
    ElMessage.error('AI 返回的数据格式有误，解析失败');
  }
};

// 文本提交解析
const handleTextSubmit = async () => {
  if (!jdText.value.trim()) {
    ElMessage.warning('请粘贴岗位 JD 文本');
    return;
  }
  loading.value = true;
  try {
    const res: any = await parseJob({ jdText: jdText.value, jobName: jobName.value });
    handleParseSuccess(res);
  } catch (e: any) {
    // request.ts 已统一提示错误
  } finally {
    loading.value = false;
  }
};

// 岗位链接提交解析
const handleUrlSubmit = async () => {
  if (!jobUrl.value.trim()) {
    ElMessage.warning('请粘贴岗位网页链接或分享口令');
    return;
  }
  loading.value = true;
  try {
    const res: any = await parseJob({ jobUrl: jobUrl.value.trim(), jobName: jobName.value });
    handleParseSuccess(res);
  } catch (e: any) {
    // request.ts 已统一提示错误
  } finally {
    loading.value = false;
  }
};

// 图片上传解析
const handleImageUpload = async (options: any) => {
  const file = options.file;
  loading.value = true;
  try {
    const res: any = await parseJob({ file, jobName: jobName.value });
    handleParseSuccess(res);
  } catch (e: any) {
    ElMessage.error('截图解析失败：' + (e?.message || '未知错误'));
  } finally {
    loading.value = false;
  }
};

// 确认添加到岗位中心
const handleAddToCenter = async () => {
  if (!parsedResult.value) return;
  const name = parsedResult.value['岗位名称'] || '未命名岗位';
  const rawJdToSave = extractedRawJd.value?.trim() || jdText.value?.trim() || parsedResult.value['职位描述'] || '';
  
  try {
    await addJob({
      jobName: name,
      rawContent: rawJdToSave,
      applicationStatus: 'PENDING',
      parsedJd: typeof parsedResult.value === 'string' ? parsedResult.value : JSON.stringify(parsedResult.value)
    });
    
    ElMessage.success('已成功添加到岗位中心！');
    showImportDialog.value = false;
    
    // 刷新列表并选中最新
    selectedJob.value = null; // 触发选中最新
    await fetchJobs();
  } catch (e: any) {
    ElMessage.error('添加失败：' + (e?.message || '未知错误'));
  }
};

const handleStageChange = async (newStatus: string) => {
  if (!selectedJob.value) return;
  try {
    await updateJobStatus(selectedJob.value.id, newStatus);
    selectedJob.value.applicationStatus = newStatus;
    const item = jobList.value.find(j => j.id === selectedJob.value.id);
    if (item) item.applicationStatus = newStatus;
    ElMessage.success(`投递进度已更新为「${getStageMeta(newStatus).label}」`);
  } catch (e: any) {
    ElMessage.error('状态更新失败：' + (e?.message || '未知错误'));
  }
};

const resetImport = () => {
  importStep.value = 1;
  jdText.value = '';
  jobUrl.value = '';
  extractedRawJd.value = '';
  jobName.value = '';
  parsedResult.value = null;
};

// --- 编辑功能 ---
const openEditDialog = () => {
  if (!selectedJob.value) return;
  editForm.value = JSON.parse(JSON.stringify(selectedJob.value.parsed));
  // 数组转为字符串以便在 textarea 编辑
  if (Array.isArray(editForm.value['核心技能'])) {
    editForm.value['核心技能文本'] = editForm.value['核心技能'].join('，');
  }
  if (Array.isArray(editForm.value['隐性要求'])) {
    editForm.value['隐性要求文本'] = editForm.value['隐性要求'].join('，');
  }
  showEditDialog.value = true;
};

const submitEdit = async () => {
  editing.value = true;
  try {
    // 字符串转回数组
    if (editForm.value['核心技能文本']) {
      editForm.value['核心技能'] = editForm.value['核心技能文本'].split(/[,，]/).map((s:string) => s.trim()).filter(Boolean);
      delete editForm.value['核心技能文本'];
    }
    if (editForm.value['隐性要求文本']) {
      editForm.value['隐性要求'] = editForm.value['隐性要求文本'].split(/[,，]/).map((s:string) => s.trim()).filter(Boolean);
      delete editForm.value['隐性要求文本'];
    }
    
    await addJob({
      id: selectedJob.value.id,
      jobName: editForm.value['岗位名称'] || selectedJob.value.jobName,
      rawContent: selectedJob.value.rawContent,
      parsedJd: JSON.stringify(editForm.value)
    });
    
    ElMessage.success('岗位信息更新成功！');
    showEditDialog.value = false;
    await fetchJobs(); // 重新加载数据
  } catch (e: any) {
    ElMessage.error('更新失败：' + (e?.message || '未知错误'));
  } finally {
    editing.value = false;
  }
};

const handleDeleteJob = () => {
  if (!selectedJob.value) return;
  ElMessageBox.confirm('确定要删除该岗位吗？', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      await deleteJob(selectedJob.value.id);
      ElMessage.success('删除成功');
      selectedJob.value = null;
      await fetchJobs();
    } catch (e: any) {
      ElMessage.error('删除失败：' + (e?.message || '未知错误'));
    }
  }).catch(() => {});
};

// --- AI 匹配报告功能 ---
const openMatchReport = async (preferId?: number | Event) => {
  if (!selectedJob.value) return;
  showMatchDialog.value = true;
  matchReport.value = null;
  selectedResumeId.value = null;
  matchLoading.value = true;
  try {
    const res: any = await listResumes();
    userResumes.value = res.map((r: any) => ({
      id: r.id,
      title: r.title
    }));
    const targetId = typeof preferId === 'number' ? preferId : compareResumeId.value;
    if (targetId && userResumes.value.some(r => r.id === targetId)) {
      selectedResumeId.value = targetId;
    } else if (userResumes.value.length > 0) {
      selectedResumeId.value = userResumes.value[0].id;
    }
  } catch (e: any) {
    ElMessage.error('获取简历列表失败');
  } finally {
    matchLoading.value = false;
  }
};

const handleGenerateMatch = async () => {
  if (!selectedResumeId.value) {
    ElMessage.warning('请先选择一份简历');
    return;
  }
  matchLoading.value = true;
  matchReport.value = null;
  try {
    const res: any = await generateRevisions(selectedResumeId.value, selectedJob.value.id);
    let parsed = typeof res === 'string' ? JSON.parse(res) : res;
    matchReport.value = parsed;
    if (typeof parsed.matchScore === 'number' && selectedJob.value?.parsed) {
      selectedJob.value.parsed['最近匹配度'] = parsed.matchScore;
    }
    // revisedResumeJson 可能是字符串或对象
    revisedJsonStr.value = typeof parsed.revisedResumeJson === 'string' 
      ? parsed.revisedResumeJson 
      : JSON.stringify(parsed.revisedResumeJson);
    ElMessage.success('匹配分析完成');
  } catch (e: any) {
    ElMessage.error('分析失败：' + (e?.message || '未知错误'));
  } finally {
    matchLoading.value = false;
  }
};

const handleApplyRevision = async () => {
  if (!selectedResumeId.value || !revisedJsonStr.value || !selectedJob.value) return;
  applying.value = true;
  try {
    const result: any = await applyRevisions(selectedResumeId.value, selectedJob.value.id, revisedJsonStr.value);
    ElMessage.success(`已生成定制简历「${result.title}」，技能命中对照已同步切换至该新简历！`);
    showMatchDialog.value = false;
    await loadCompareResumes(result?.id);
  } catch (e: any) {
    ElMessage.error('采纳失败：' + (e?.message || '未知错误'));
  } finally {
    applying.value = false;
  }
};
</script>

<template>
  <div class="boss-layout-page">
    <div class="page-header">
      <div style="display:flex; align-items:center; gap:16px; flex-wrap:wrap;">
        <h2>🎯 岗位中心与投递跟进</h2>
        <el-radio-group v-model="stageFilter" size="small">
          <el-radio-button label="ALL">全部 ({{ jobList.length }})</el-radio-button>
          <el-radio-button v-for="s in stageOptions" :key="s.value" :label="s.value">
            {{ s.label }}
          </el-radio-button>
        </el-radio-group>
      </div>
      <el-button type="primary" :icon="Plus" @click="resetImport(); showImportDialog = true" round>导入目标岗位</el-button>
    </div>

    <div class="boss-container" v-loading="listLoading">
      <!-- 左侧列表 -->
      <div class="boss-sidebar">
        <div v-if="filteredJobList.length === 0" class="empty-list">
          {{ stageFilter === 'ALL' ? '暂无岗位，请点击右上角导入' : '该投递阶段下暂无岗位' }}
        </div>
        <div 
          v-for="job in filteredJobList" 
          :key="job.id" 
          class="job-card" 
          :class="{ active: selectedJob?.id === job.id }"
          @click="selectJob(job)"
        >
          <div class="card-top">
            <span class="job-title">{{ job.parsed?.['岗位名称'] || job.jobName }}</span>
            <span class="job-salary">{{ job.parsed?.['薪资范围'] || '面议' }}</span>
          </div>
          <div class="card-tags">
            <el-tag size="small" :type="getStageMeta(job.applicationStatus).tagType" effect="light">
              {{ getStageMeta(job.applicationStatus).label }}
            </el-tag>
            <el-tag v-if="typeof job.parsed?.['最近匹配度'] === 'number'" size="small" type="success" effect="plain">
              匹配 {{ job.parsed['最近匹配度'] }}%
            </el-tag>
            <span>{{ job.parsed?.['工作地点'] || '未知' }}</span>
            <span>{{ job.parsed?.['经验要求'] || '经验不限' }}</span>
          </div>
          <div class="card-time">导入于 {{ job.createTime }}</div>
        </div>
      </div>

      <!-- 右侧详情 -->
      <div class="boss-content">
        <div v-if="selectedJob" class="detail-wrapper">
          <div class="detail-header">
            <div class="detail-title-row">
              <h1>{{ selectedJob.parsed?.['岗位名称'] || selectedJob.jobName }}</h1>
              <div class="title-right">
                <span class="detail-salary" style="margin-right: 16px;">{{ selectedJob.parsed?.['薪资范围'] || '面议' }}</span>
                <el-select
                  :model-value="selectedJob.applicationStatus || 'PENDING'"
                  @change="handleStageChange"
                  size="default"
                  style="width: 130px; margin-right: 12px;"
                  aria-label="投递进度阶段"
                >
                  <el-option v-for="s in stageOptions" :key="s.value" :label="s.label" :value="s.value" />
                </el-select>
                <el-button type="success" plain round @click="openMatchReport">匹配分析</el-button>
                <el-button :icon="Edit" circle @click="openEditDialog" style="margin-left: 16px;"></el-button>
                <el-button :icon="Delete" type="danger" circle @click="handleDeleteJob" style="margin-left: 10px;"></el-button>
              </div>
            </div>
            <div class="detail-meta">
              <span><el-icon><Location /></el-icon> {{ selectedJob.parsed?.['工作地点'] || '未知' }}</span>
              <el-divider direction="vertical" />
              <span><el-icon><Briefcase /></el-icon> {{ selectedJob.parsed?.['经验要求'] || '经验不限' }}</span>
              <el-divider direction="vertical" />
              <span><el-icon><CollectionTag /></el-icon> {{ selectedJob.parsed?.['学历要求'] || '学历不限' }}</span>
              <template v-if="selectedJob.parsed?.['岗位链接']">
                <el-divider direction="vertical" />
                <a :href="selectedJob.parsed['岗位链接']" target="_blank" rel="noopener noreferrer" class="source-url-link">
                  🔗 查看原招聘页 ↗
                </a>
              </template>
            </div>
          </div>

          <div class="detail-body">
            <!-- 简历技能命中率实时可视化对照卡 (仿 iOS 圆角面板) -->
            <section v-if="skillHitAnalysis" class="skill-hit-card">
              <div class="hit-card-top">
                <div class="hit-title-wrap">
                  <h3>🎯 简历技能命中率实时对照</h3>
                  <span v-if="skillHitAnalysis.hasResume" class="hit-rate-pill" :class="skillHitAnalysis.hitRate >= 70 ? 'good' : (skillHitAnalysis.hitRate >= 40 ? 'mid' : 'low')">
                    已命中 {{ skillHitAnalysis.matched.length }} / {{ skillHitAnalysis.total }} 项 · {{ skillHitAnalysis.hitRate }}%
                  </span>
                </div>
                <div class="hit-controls">
                  <el-select
                    v-if="compareResumeList.length > 0"
                    v-model="compareResumeId"
                    size="default"
                    style="width: 220px;"
                    aria-label="选择用于对照技能命中率的简历"
                  >
                    <el-option v-for="r in compareResumeList" :key="r.id" :label="r.title" :value="r.id" />
                  </el-select>
                  <el-button
                    v-if="compareResumeList.length > 0"
                    type="primary"
                    round
                    size="default"
                    @click="openMatchReport(compareResumeId || undefined)"
                  >
                    ✨ 针对缺失词 AI 精修简历
                  </el-button>
                  <router-link v-else to="/resume?upload=true" class="upload-first-link">
                    先上传一份简历开启对照 →
                  </router-link>
                </div>
              </div>

              <el-progress
                v-if="skillHitAnalysis.hasResume"
                :percentage="skillHitAnalysis.hitRate"
                :show-text="false"
                :stroke-width="8"
                :color="skillHitAnalysis.hitRate >= 70 ? '#10b981' : (skillHitAnalysis.hitRate >= 40 ? '#3b82f6' : '#f59e0b')"
                style="margin: 12px 0 16px;"
              />

              <div class="hit-columns">
                <div class="hit-col matched-col">
                  <span class="col-head">✓ 简历已命中 ({{ skillHitAnalysis.matched.length }})</span>
                  <div class="pill-list">
                    <span v-for="(item, idx) in skillHitAnalysis.matched" :key="'m'+idx" class="kw-pill hit">
                      ✓ {{ item.name }}
                    </span>
                    <span v-if="!skillHitAnalysis.matched.length" class="empty-kw">当前所选简历暂未直接命中上述关键词</span>
                  </div>
                </div>
                <div class="hit-col missing-col">
                  <span class="col-head">+ 待补充 / 建议在项目中突出 ({{ skillHitAnalysis.missing.length }})</span>
                  <div class="pill-list">
                    <span v-for="(item, idx) in skillHitAnalysis.missing" :key="'x'+idx" class="kw-pill miss">
                      + {{ item.name }}{{ item.kind === 'bonus' ? ' (加分)' : '' }}
                    </span>
                    <span v-if="!skillHitAnalysis.missing.length" class="empty-kw success">🎉 太棒了！已全量覆盖该岗位核心与加分技能词</span>
                  </div>
                </div>
              </div>
            </section>

            <h3>职位描述</h3>
            <div class="skill-tags" v-if="selectedJob.parsed?.['核心技能']?.length">
              <el-tag v-for="(skill, i) in selectedJob.parsed['核心技能']" :key="i" type="info" effect="plain">{{ skill }}</el-tag>
            </div>
            <div class="desc-text">{{ selectedJob.parsed?.['职位描述'] || '无详细描述' }}</div>

            <h3 v-if="selectedJob.parsed?.['隐性要求']?.length" style="margin-top: 30px;">隐性要求 / 加分项</h3>
            <div class="skill-tags" v-if="selectedJob.parsed?.['隐性要求']?.length">
              <el-tag v-for="(req, i) in selectedJob.parsed['隐性要求']" :key="i" type="warning" effect="light">{{ req }}</el-tag>
            </div>

            <template v-if="selectedJob.rawContent && selectedJob.rawContent !== '手动解析导入'">
              <h3 style="margin-top: 30px;">原始 JD 全文快照</h3>
              <div class="raw-jd-box">{{ selectedJob.rawContent }}</div>
            </template>
          </div>
        </div>
        <div v-else class="empty-detail">
          <el-icon :size="48" color="#cbd5e1"><Document /></el-icon>
          <p>请在左侧选择岗位查看详情</p>
        </div>
      </div>
    </div>

    <!-- 导入弹窗 -->
    <el-dialog v-model="showImportDialog" :title="importStep === 1 ? '导入目标岗位' : '确认岗位解析结果'" width="680px">
      <!-- 步骤1: 上传区 -->
      <div v-if="importStep === 1">
        <el-tabs v-model="activeTab">
          <el-tab-pane label="粘贴文本" name="text">
            <div v-loading="loading" element-loading-text="AI 正在解析 JD...">
              <el-input v-model="jobName" placeholder="岗位名称（可选）" class="mb-3" />
              <el-input v-model="jdText" type="textarea" :rows="8" placeholder="粘贴 JD 文本（或直接粘贴岗位链接）..." class="mb-3" />
              <el-button type="primary" @click="handleTextSubmit" style="width: 100%">解析文本</el-button>
            </div>
          </el-tab-pane>
          <el-tab-pane label="上传截图" name="image">
            <div v-loading="loading" element-loading-text="AI 正在识别截图...">
              <el-input v-model="jobName" placeholder="岗位名称（可选）" class="mb-3" />
              <el-upload drag :auto-upload="true" :show-file-list="false" :http-request="handleImageUpload" accept=".png,.jpg,.jpeg">
                <el-icon :size="48" color="#3b82f6"><Upload /></el-icon>
                <div class="el-upload__text">拖拽截图到这里，或 <em>点击上传</em></div>
              </el-upload>
            </div>
          </el-tab-pane>
          <el-tab-pane label="🔗 粘贴岗位链接" name="url">
            <div v-loading="loading" element-loading-text="正在抓取网页正文并调用 AI 拆解岗位要求...">
              <el-input v-model="jobName" placeholder="岗位名称（可选，未填将由 AI 自动识别）" class="mb-3" />
              <el-input
                v-model="jobUrl"
                type="textarea"
                :rows="4"
                placeholder="粘贴岗位网页链接，或直接粘贴招聘 App 分享出来的带链接文字（例如：https://jobs.feishu.cn/...）"
                class="mb-3"
              />
              <div class="url-parse-tip mb-3">
                💡 <strong>双通道智能抓取</strong>：支持企业招聘官网、飞书招聘、实习僧、牛客等公开岗位链接（内置直连 HTML 提取 + Jina Reader 云端动态渲染）。若部分平台（如 Boss直聘）触发强制滑块验证拦截，系统会自动提醒您切换为「粘贴文本」或「上传截图」，且<strong>绝不扣减您的 AI 额度</strong>。
              </div>
              <el-button type="primary" @click="handleUrlSubmit" style="width: 100%">抓取链接并解析岗位要求</el-button>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>

      <!-- 步骤2: 预览区 -->
      <div v-if="importStep === 2 && parsedResult">
        <div class="preview-card">
          <div class="p-header">
            <h3>{{ parsedResult['岗位名称'] || '未命名' }}</h3>
            <span class="p-salary">{{ parsedResult['薪资范围'] || '面议' }}</span>
          </div>
          <div class="p-tags">
            <span>{{ parsedResult['工作地点'] || '不限' }}</span> |
            <span>{{ parsedResult['经验要求'] || '不限' }}</span> |
            <span>{{ parsedResult['学历要求'] || '不限' }}</span>
          </div>
          <div class="p-body">
            <h4>技能要求：</h4>
            <div class="mb-3" style="display: flex; gap: 6px; flex-wrap: wrap;">
               <el-tag size="small" type="info" v-for="tag in parsedResult['核心技能']" :key="tag">{{ tag }}</el-tag>
            </div>
            <h4>职责描述：</h4>
            <p>{{ parsedResult['职位描述'] }}</p>
          </div>
        </div>
      </div>

      <template #footer v-if="importStep === 2">
        <el-button @click="importStep = 1">返回重试</el-button>
        <el-button type="primary" @click="handleAddToCenter">确认添加</el-button>
      </template>
    </el-dialog>

    <!-- 编辑弹窗 -->
    <el-dialog v-model="showEditDialog" title="编辑岗位信息" width="600px">
      <!-- ... -->
      <el-form :model="editForm" label-width="90px" v-loading="editing">
        <el-form-item label="岗位名称">
          <el-input v-model="editForm['岗位名称']" />
        </el-form-item>
        <el-form-item label="薪资范围">
          <el-input v-model="editForm['薪资范围']" placeholder="例如：15-25K·13薪" />
        </el-form-item>
        <el-row>
          <el-col :span="8">
            <el-form-item label="工作地点">
              <el-input v-model="editForm['工作地点']" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="经验要求">
              <el-input v-model="editForm['经验要求']" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="学历要求">
              <el-input v-model="editForm['学历要求']" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="核心技能">
          <el-input v-model="editForm['核心技能文本']" placeholder="多个技能用逗号分隔" />
        </el-form-item>
        <el-form-item label="隐性要求">
          <el-input v-model="editForm['隐性要求文本']" placeholder="多个要求用逗号分隔" />
        </el-form-item>
        <el-form-item label="职位描述">
          <el-input v-model="editForm['职位描述']" type="textarea" :rows="6" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showEditDialog = false">取消</el-button>
        <el-button type="primary" @click="submitEdit" :loading="editing">保存更新</el-button>
      </template>
    </el-dialog>

    <!-- AI 匹配与优化报告弹窗 -->
    <el-dialog v-model="showMatchDialog" title="AI 简历匹配与优化分析" width="700px" custom-class="match-dialog">
      <div v-loading="matchLoading" element-loading-text="AI 正在深度对比简历与 JD...">
        <!-- 选择简历阶段 -->
        <div v-if="!matchReport" class="select-resume-box">
          <p style="margin-top:0; color:#475569;">请选择一份要用于匹配该岗位的简历：</p>
          <el-select v-model="selectedResumeId" placeholder="选择简历" style="width: 100%; margin-bottom: 20px;">
            <el-option v-for="r in userResumes" :key="r.id" :label="r.title" :value="r.id" />
          </el-select>
          <el-button type="primary" size="large" style="width:100%" @click="handleGenerateMatch" :disabled="!selectedResumeId">
            开始 AI 评估
          </el-button>
        </div>

        <!-- 报告展示阶段 -->
        <div v-else class="match-report">
          <div class="report-score-card">
            <div class="score-circle" :class="{'high': matchReport.matchScore >= 80, 'med': matchReport.matchScore >= 60 && matchReport.matchScore < 80, 'low': matchReport.matchScore < 60}">
              {{ matchReport.matchScore }}<span style="font-size: 14px;">分</span>
            </div>
            <div class="score-desc">
              <h3>综合匹配度</h3>
              <p v-if="matchReport.matchScore >= 80" style="color: #10b981;">匹配度极高，建议立即投递！</p>
              <p v-else-if="matchReport.matchScore >= 60" style="color: #f59e0b;">匹配度一般，有待优化空间。</p>
              <p v-else style="color: #ef4444;">差距较大，请仔细查看缺失技能。</p>
            </div>
          </div>

          <div v-if="matchReport.missingKeywords && matchReport.missingKeywords.length" class="report-section">
            <h4>🚨 缺失的核心技能/关键词</h4>
            <div class="skill-tags">
              <el-tag v-for="(kw, i) in matchReport.missingKeywords" :key="i" type="danger" effect="light">{{ kw }}</el-tag>
            </div>
          </div>

          <div class="report-section">
            <h4>💡 简历优化建议</h4>
            <ul class="suggestion-list">
              <li v-for="(sug, i) in matchReport.suggestions" :key="i">{{ sug }}</li>
            </ul>
          </div>

          <div v-if="Array.isArray(matchReport.changeLog) && matchReport.changeLog.length" class="report-section">
            <h4>🔍 证据门控 · 局部改写对照审阅 (Before vs After)</h4>
            <p class="diff-notice">所有改写均基于您原简历事实提炼，严禁虚构经历。请逐项核对以下修改内容与依据后再确认采纳：</p>
            <div v-for="(item, idx) in matchReport.changeLog" :key="idx" class="diff-card">
              <div class="diff-card-head">
                <el-tag size="small" type="primary" effect="plain">{{ item.section || '简历模块' }}</el-tag>
                <span class="diff-rationale" v-if="item.rationale">依据：{{ item.rationale }}</span>
              </div>
              <div class="diff-row before-row" v-if="item.before">
                <span class="diff-badge">改前</span>
                <p>{{ item.before }}</p>
              </div>
              <div class="diff-row after-row" v-if="item.after">
                <span class="diff-badge">改后</span>
                <p>{{ item.after }}</p>
              </div>
            </div>
          </div>

          <div class="report-actions" v-if="matchReport.revisedResumeJson">
            <el-button type="success" size="large" style="width:100%; margin-top:20px;" :loading="applying" @click="handleApplyRevision">
              核对无误，采纳优化并生成岗位专属简历版本
            </el-button>
          </div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.boss-layout-page {
  height: calc(100vh - 100px);
  display: flex;
  flex-direction: column;
}
.page-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}
.page-header h2 { margin: 0; color: #1e293b; }

.boss-container {
  display: flex;
  gap: 20px;
  flex: 1;
  min-height: 0;
}

/* 左侧列表 (iOS 毛玻璃圆角风格) */
.boss-sidebar {
  width: 320px;
  background: rgba(255, 255, 255, 0.86);
  backdrop-filter: saturate(180%) blur(22px);
  -webkit-backdrop-filter: saturate(180%) blur(22px);
  border-radius: 24px;
  padding: 14px;
  overflow-y: auto;
  border: 0.5px solid rgba(255, 255, 255, 0.88);
  box-shadow: var(--ios-shadow-card);
  animation: iosSpringFadeUp 0.44s var(--ios-spring) both;
}
.empty-list { text-align: center; color: #8e8e93; margin-top: 40px; font-size: 14px; }
.job-card {
  background: rgba(118, 118, 128, 0.065);
  border-radius: 18px;
  padding: 15px 16px;
  margin-bottom: 10px;
  cursor: pointer;
  border: 1px solid transparent;
  transition: transform 0.3s var(--ios-spring-bouncy), background-color 0.2s ease, border-color 0.2s ease, box-shadow 0.25s var(--ios-spring);
}
.job-card:hover { background: rgba(118, 118, 128, 0.11); transform: translateY(-1.5px); }
.job-card.active { background: rgba(0, 122, 255, 0.1); border-color: rgba(0, 122, 255, 0.48); box-shadow: 0 6px 16px rgba(0, 122, 255, 0.1); }
.card-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; }
.job-title { font-size: 15px; font-weight: 600; color: #1c1c1e; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.job-salary { font-size: 15px; font-weight: 650; color: var(--ios-orange); }
.card-tags { font-size: 12px; color: rgba(60, 60, 67, 0.68); display: flex; gap: 6px; margin-bottom: 10px; flex-wrap: wrap; align-items: center; }
.card-tags span { background: rgba(255, 255, 255, 0.85); padding: 2px 8px; border-radius: 999px; border: 0.5px solid rgba(60, 60, 67, 0.12); }
.card-time { font-size: 12px; color: #8e8e93; }

/* 右侧详情 */
.boss-content {
  flex: 1;
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: saturate(180%) blur(22px);
  -webkit-backdrop-filter: saturate(180%) blur(22px);
  border-radius: 24px;
  border: 0.5px solid rgba(255, 255, 255, 0.9);
  box-shadow: var(--ios-shadow-card);
  overflow-y: auto;
  animation: iosSpringFadeUp 0.48s var(--ios-spring) both;
}
.empty-detail { height: 100%; display: flex; flex-direction: column; align-items: center; justify-content: center; color: #94a3b8; }
.empty-detail p { margin-top: 16px; }

.detail-wrapper { padding: 32px; }
.detail-header { border-bottom: 1px solid #f1f5f9; padding-bottom: 24px; margin-bottom: 24px; }
.detail-title-row { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.detail-title-row h1 { margin: 0; font-size: 28px; color: #0f172a; }
.title-right { display: flex; align-items: center; }
.detail-salary { font-size: 28px; font-weight: 600; color: #f97316; }
.detail-meta { display: flex; align-items: center; gap: 12px; color: #475569; font-size: 15px; flex-wrap: wrap; }
.source-url-link { color: #2563eb; font-weight: 600; text-decoration: none; font-size: 14px; }
.source-url-link:hover { text-decoration: underline; }
.url-parse-tip { background: #eff6ff; border: 1px solid #bfdbfe; color: #1e40af; border-radius: 14px; padding: 12px 14px; font-size: 12.5px; line-height: 1.6; }

.detail-body h3 { font-size: 16px; color: #1e293b; margin: 0 0 16px 0; }
.skill-tags { display: flex; flex-wrap: wrap; gap: 10px; margin-bottom: 20px; }
.desc-text { font-size: 14px; color: #334155; line-height: 1.85; white-space: pre-wrap; background: #f8fafc; padding: 18px 20px; border-radius: 16px; border: 1px solid #eef2f6; }

/* 简历技能命中率实时对照卡片 */
.skill-hit-card {
  background: linear-gradient(135deg, #f8fafd 0%, #f1f5fb 100%);
  border: 1px solid #e2e8f0;
  border-radius: 22px;
  padding: 20px 22px;
  margin-bottom: 26px;
}
.hit-card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.hit-title-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.hit-title-wrap h3 {
  margin: 0 !important;
  font-size: 16px;
}
.hit-rate-pill {
  padding: 3px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}
.hit-rate-pill.good { background: #ecfdf5; color: #059669; }
.hit-rate-pill.mid { background: #eff6ff; color: #2563eb; }
.hit-rate-pill.low { background: #fffbeb; color: #d97706; }

.hit-controls {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.upload-first-link {
  color: #2563eb;
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
}
.hit-columns {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}
.hit-col {
  background: #ffffff;
  border: 1px solid #eef2f6;
  border-radius: 16px;
  padding: 14px 16px;
}
.col-head {
  display: block;
  font-size: 12.5px;
  font-weight: 700;
  color: #475569;
  margin-bottom: 10px;
}
.pill-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.kw-pill {
  padding: 4px 11px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
}
.kw-pill.hit {
  background: #ecfdf5;
  color: #059669;
  border: 1px solid #a7f3d0;
}
.kw-pill.miss {
  background: #fff7ed;
  color: #c2410c;
  border: 1px solid #fed7aa;
}
.empty-kw {
  font-size: 12.5px;
  color: #94a3b8;
}
.empty-kw.success {
  color: #059669;
  font-weight: 600;
}

/* 弹窗预览 */
.mb-3 { margin-bottom: 16px; }
.preview-card { background: #f8fafc; border: 1px solid #e2e8f0; border-radius: 16px; padding: 20px; }
.p-header { display: flex; justify-content: space-between; margin-bottom: 8px; }
.p-header h3 { margin: 0; font-size: 18px; color: #0f172a; }
.p-salary { color: #f97316; font-weight: 600; font-size: 18px; }
.p-tags { color: #64748b; font-size: 13px; margin-bottom: 16px; }
.p-body h4 { margin: 0 0 8px 0; font-size: 14px; color: #334155; }
.p-body p { margin: 0; font-size: 13px; color: #475569; line-height: 1.6; white-space: pre-wrap; }

/* 匹配报告样式 */
.select-resume-box { padding: 20px 0; }
.report-score-card { display: flex; align-items: center; gap: 24px; padding: 24px; background: #f8fafc; border-radius: 12px; margin-bottom: 24px; }
.score-circle { width: 80px; height: 80px; border-radius: 50%; display: flex; align-items: center; justify-content: center; font-size: 32px; font-weight: bold; color: white; box-shadow: 0 4px 12px rgba(0,0,0,0.1); }
.score-circle.high { background: linear-gradient(135deg, #10b981, #059669); }
.score-circle.med { background: linear-gradient(135deg, #f59e0b, #d97706); }
.score-circle.low { background: linear-gradient(135deg, #ef4444, #b91c1c); }
.score-desc h3 { margin: 0 0 8px 0; color: #0f172a; font-size: 20px; }
.score-desc p { margin: 0; font-size: 15px; }

.report-section { margin-bottom: 24px; }
.report-section h4 { margin: 0 0 12px 0; font-size: 16px; color: #1e293b; }
.suggestion-list { margin: 0; padding-left: 20px; color: #475569; font-size: 14px; line-height: 1.8; }
.suggestion-list li { margin-bottom: 8px; }
.raw-jd-box { background: #f8fafc; border: 1px solid #eef2f6; border-radius: 16px; padding: 16px 18px; font-size: 13px; color: #475569; line-height: 1.75; white-space: pre-wrap; max-height: 260px; overflow-y: auto; }
.diff-notice { margin: 0 0 12px 0; font-size: 12px; color: #64748b; }
.diff-card { border: 1px solid #e2e8f0; border-radius: 14px; padding: 14px; margin-bottom: 12px; background: #fcfdff; }
.diff-card-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 8px; flex-wrap: wrap; }
.diff-rationale { font-size: 12px; color: #64748b; }
.diff-row { display: flex; align-items: flex-start; gap: 8px; padding: 10px 12px; border-radius: 10px; font-size: 13px; line-height: 1.6; margin-top: 6px; }
.diff-row p { margin: 0; white-space: pre-wrap; flex: 1; }
.before-row { background: #fef2f2; color: #991b1b; }
.after-row { background: #ecfdf5; color: #065f46; }
.diff-badge { font-size: 11px; font-weight: 700; padding: 1px 6px; border-radius: 4px; background: rgba(255,255,255,0.75); flex-shrink: 0; }
</style>
