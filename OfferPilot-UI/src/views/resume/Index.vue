<script setup lang="ts">
import { ref, onMounted, watch, computed } from 'vue';
import { useRoute } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import { Plus, Document, Upload, Edit, Delete, RefreshLeft, Printer } from '@element-plus/icons-vue';
import { uploadResume, listResumes, listResumeVersions, rollbackResumeVersion, deleteResume } from '../../api/resume';
import type { ResumeVersionItem } from '../../api/resume';
import request from '../../utils/request';

const route = useRoute();
const listLoading = ref(true);
const resumeList = ref<any[]>([]);
const selectedResume = ref<any>(null);

// 版本管理相关
const versionList = ref<ResumeVersionItem[]>([]);
const selectedVersionNum = ref<number | null>(null);
const rollingBack = ref(false);

// 多套高保真 A4 简历模板切换（classic: 经典蓝白 | minimal: 极简黑白 | modern: 现代技术）
type ResumeTpl = 'classic' | 'minimal' | 'modern';
const savedTpl = localStorage.getItem('offerpilot_resume_tpl') as ResumeTpl | null;
const resumeTemplate = ref<ResumeTpl>(
  savedTpl && ['classic', 'minimal', 'modern'].includes(savedTpl) ? savedTpl : 'classic'
);
watch(resumeTemplate, val => {
  try { localStorage.setItem('offerpilot_resume_tpl', val); } catch { /* ignore */ }
});

const latestVersionNum = computed(() =>
  versionList.value.length > 0 ? versionList.value[0].versionNum : (selectedResume.value?.versionNum || 1)
);
const isPreviewingHistory = computed(
  () => selectedVersionNum.value != null && selectedVersionNum.value !== latestVersionNum.value
);

const activeParsed = computed<any>(() => {
  if (!selectedResume.value) return null;
  if (selectedVersionNum.value != null && versionList.value.length > 0) {
    const match = versionList.value.find(v => v.versionNum === selectedVersionNum.value);
    if (match) {
      try {
        return typeof match.parsedContent === 'string' ? JSON.parse(match.parsedContent || '{}') : match.parsedContent;
      } catch {
        return { '原始内容': match.parsedContent };
      }
    }
  }
  return selectedResume.value.parsed;
});

// 组装双列个人信息条目（自动补全毕业院校与学历兜底，过滤空项）
const personalInfoPairs = computed(() => {
  const p = activeParsed.value || {};
  const firstEdu = Array.isArray(p['教育经历']) && p['教育经历'].length > 0 ? p['教育经历'][0] : {};
  const candidates: Array<{ label: string; value: string }> = [
    { label: '姓　　名', value: p['姓名'] || p.name || '' },
    { label: '出生年月', value: p['出生年月'] || p['生日'] || '' },
    { label: '民　　族', value: p['民族'] || '' },
    { label: '身　　高', value: p['身高'] || '' },
    { label: '电　　话', value: p['联系方式'] || p['电话'] || p.phone || '' },
    { label: '政治面貌', value: p['政治面貌'] || '' },
    { label: '邮　　箱', value: p['邮箱'] || p.email || '' },
    { label: '毕业院校', value: p['毕业院校'] || firstEdu?.['学校'] || '' },
    { label: '住　　址', value: p['住址'] || p['现居地'] || p['地址'] || '' },
    { label: '学　　历', value: p['学历'] || firstEdu?.['学历'] || '' },
    { label: '求职意向', value: p['求职意向'] || '' }
  ];
  return candidates.filter(item => item.value && String(item.value).trim() !== '');
});

const getProjectDesc = (proj: any): string => {
  if (!proj || typeof proj === 'string') return '';
  return proj['项目描述'] || proj['描述'] || proj['职责'] || proj['主要职责'] || proj.description || '';
};

const getWorkDesc = (work: any): string => {
  if (!work || typeof work === 'string') return '';
  return work['工作描述'] || work['描述'] || work['职责'] || work.description || '';
};

// 上传弹窗
const showUploadDialog = ref(false);
const uploading = ref(false);

// 全维度编辑弹窗
const showEditDialog = ref(false);
const editTab = ref('basic');
const editForm = ref<any>({});
const editing = ref(false);

const loadVersions = async (resumeId: number) => {
  try {
    const list = await listResumeVersions(resumeId);
    versionList.value = Array.isArray(list) ? list : [];
    selectedVersionNum.value = versionList.value.length > 0 ? versionList.value[0].versionNum : 1;
  } catch {
    versionList.value = [];
    selectedVersionNum.value = selectedResume.value?.versionNum || 1;
  }
};

watch(() => selectedResume.value?.id, (newId) => {
  if (newId) {
    loadVersions(newId);
  } else {
    versionList.value = [];
    selectedVersionNum.value = null;
  }
});

const fetchResumes = async () => {
  listLoading.value = true;
  try {
    const res: any = await listResumes();
    resumeList.value = res.map((item: any) => {
      let parsed = {};
      try {
        parsed = typeof item.parsedContent === 'string' ? JSON.parse(item.parsedContent || '{}') : item.parsedContent;
      } catch {
        parsed = { '原始内容': item.parsedContent };
      }
      return {
        id: item.id,
        fileName: item.title,
        versionNum: item.versionNum || 1,
        createTime: item.createTime,
        avatarBase64: item.avatarBase64 || null,
        parsed
      };
    });
    const targetId = route.query.id ? Number(route.query.id) : null;
    if (targetId) {
      const match = resumeList.value.find(r => r.id === targetId);
      if (match) selectedResume.value = match;
    } else if (selectedResume.value) {
      const found = resumeList.value.find(r => r.id === selectedResume.value.id);
      if (found) {
        selectedResume.value = found;
        await loadVersions(found.id);
      } else if (resumeList.value.length > 0) {
        selectedResume.value = resumeList.value[0];
      }
    } else if (resumeList.value.length > 0) {
      selectedResume.value = resumeList.value[0];
    }
  } catch {
    ElMessage.error('加载历史简历失败');
  } finally {
    listLoading.value = false;
  }
};

onMounted(() => {
  fetchResumes();
  if (route.query.upload === 'true') {
    showUploadDialog.value = true;
  }
});

const handleFileUpload = async (options: any) => {
  const file = options.file;
  uploading.value = true;
  try {
    await uploadResume(file);
    ElMessage.success('简历上传并全维度解析成功！');
    showUploadDialog.value = false;
    selectedResume.value = null;
    await fetchResumes();
  } catch (e: any) {
    ElMessage.error('简历解析失败：' + (e?.message || '未知错误'));
  } finally {
    uploading.value = false;
  }
};

const handleRollbackVersion = async () => {
  if (!selectedResume.value || !selectedVersionNum.value) return;
  const targetVer = selectedVersionNum.value;
  ElMessageBox.confirm(
    `确定将历史版本 v${targetVer} 恢复并生成为当前最新简历版本吗？（原有历史记录仍完整保留）`,
    '版本回滚确认',
    { confirmButtonText: '确认回滚', cancelButtonText: '取消', type: 'info' }
  ).then(async () => {
    rollingBack.value = true;
    try {
      const res: any = await rollbackResumeVersion(selectedResume.value.id, targetVer);
      ElMessage.success(`已成功从 v${targetVer} 恢复并生成最新版 v${res.versionNum}`);
      await fetchResumes();
    } catch (e: any) {
      ElMessage.error('版本回滚失败：' + (e?.message || '未知错误'));
    } finally {
      rollingBack.value = false;
    }
  }).catch(() => {});
};

// --- 全维度编辑功能 ---
const openEditDialog = () => {
  if (!selectedResume.value || !activeParsed.value) return;
  const copy = JSON.parse(JSON.stringify(activeParsed.value));
  copy['教育经历'] = Array.isArray(copy['教育经历']) ? copy['教育经历'] : [];
  copy['项目经历'] = Array.isArray(copy['项目经历']) ? copy['项目经历'] : [];
  copy['项目经历'].forEach((p: any) => {
    if (p && typeof p === 'object' && !p['项目描述'] && (p['描述'] || p.description)) {
      p['项目描述'] = p['描述'] || p.description;
    }
  });
  copy['_技能栈文本'] = Array.isArray(copy['技能栈']) ? copy['技能栈'].join('，') : '';
  copy['_技能证书文本'] = Array.isArray(copy['技能证书']) ? copy['技能证书'].join('\n') : (copy['技能证书'] || '');
  editForm.value = copy;
  editTab.value = 'basic';
  showEditDialog.value = true;
};

const addProjectRow = () => {
  editForm.value['项目经历'].push({
    '项目名称': '',
    '时间': '',
    '项目类型': '',
    '角色': '',
    '项目描述': ''
  });
};

const removeProjectRow = (idx: number) => {
  editForm.value['项目经历'].splice(idx, 1);
};

const submitEdit = async () => {
  editing.value = true;
  try {
    const payloadObj = JSON.parse(JSON.stringify(editForm.value));
    payloadObj['技能栈'] = (payloadObj['_技能栈文本'] || '')
      .split(/[,，]/)
      .map((s: string) => s.trim())
      .filter(Boolean);
    payloadObj['技能证书'] = (payloadObj['_技能证书文本'] || '')
      .split(/\r?\n/)
      .map((s: string) => s.trim())
      .filter(Boolean);
    delete payloadObj['_技能栈文本'];
    delete payloadObj['_技能证书文本'];

    await request.post('/api/resume-revisions/apply', {
      resumeId: selectedResume.value.id,
      appliedJson: JSON.stringify(payloadObj)
    });
    ElMessage.success('简历已保存并生成新版本！');
    showEditDialog.value = false;
    await fetchResumes();
  } catch (e: any) {
    ElMessage.error('保存失败：' + (e?.message || '未知错误'));
  } finally {
    editing.value = false;
  }
};

const handleDeleteResume = () => {
  if (!selectedResume.value) return;
  ElMessageBox.confirm('确定要删除该简历吗？所有版本也将被清除。', '提示', {
    confirmButtonText: '确定',
    cancelButtonText: '取消',
    type: 'warning'
  }).then(async () => {
    try {
      await deleteResume(selectedResume.value.id);
      ElMessage.success('删除成功');
      selectedResume.value = null;
      await fetchResumes();
    } catch (e: any) {
      ElMessage.error('删除失败：' + (e?.message || '未知错误'));
    }
  }).catch(() => {});
};

// 高保真导出 A4 PDF（不弹 ElMessage 以免被打印进画面，并临时清空网页标题消除页眉干扰）
const handleExportPdf = () => {
  if (!selectedResume.value) return;
  const prevTitle = document.title;
  const candidateName = activeParsed.value?.['姓名'] || selectedResume.value.fileName || '个人简历';
  document.title = `${candidateName}_个人简历`;
  const restore = () => {
    document.title = prevTitle;
    window.removeEventListener('afterprint', restore);
  };
  window.addEventListener('afterprint', restore);
  setTimeout(() => {
    window.print();
  }, 80);
};
</script>

<template>
  <div class="boss-layout-page">
    <div class="page-header no-print">
      <h2>📄 简历中心</h2>
      <el-button type="primary" :icon="Plus" @click="showUploadDialog = true" round>导入新简历</el-button>
    </div>

    <div class="boss-container" v-loading="listLoading">
      <!-- 左侧简历版本列表 -->
      <div class="boss-sidebar no-print">
        <div v-if="resumeList.length === 0" class="empty-list">
          暂无简历，请点击右上角导入
        </div>
        <div 
          v-for="resume in resumeList" 
          :key="resume.id" 
          class="job-card" 
          :class="{ active: selectedResume?.id === resume.id }"
          @click="selectedResume = resume"
        >
          <div class="card-top">
            <span class="job-title">{{ resume.fileName }}</span>
            <el-tag size="small" type="info" effect="plain" round>v{{ resume.versionNum || 1 }}</el-tag>
          </div>
          <div class="card-tags">
            <el-tag v-if="resume.fileName.includes('(针对:')" size="small" type="success" effect="light" round>岗位定制</el-tag>
            <span v-if="resume.parsed?.['姓名']">{{ resume.parsed['姓名'] }}</span>
            <span v-if="resume.parsed?.['教育经历']?.[0]?.['学校']">{{ resume.parsed['教育经历'][0]['学校'] }}</span>
          </div>
          <div class="card-time">导入于 {{ resume.createTime }}</div>
        </div>
      </div>

      <!-- 右侧高保真 A4 简历预览与操作区 -->
      <div class="boss-content">
        <template v-if="selectedResume && activeParsed">
          <!-- 顶部操作工具栏（打印时完全隐藏） -->
          <div class="resume-toolbar no-print">
            <div class="toolbar-left">
              <span class="record-badge">{{ selectedResume.fileName }}</span>
              <el-select
                v-if="versionList.length > 0"
                v-model="selectedVersionNum"
                size="default"
                style="width: 205px;"
                aria-label="简历版本选择"
              >
                <el-option
                  v-for="v in versionList"
                  :key="v.versionNum"
                  :label="`v${v.versionNum}${v.versionNum === latestVersionNum ? ' (当前最新)' : ''}${v.createTime ? ' · ' + v.createTime.slice(5, 16) : ''}`"
                  :value="v.versionNum"
                />
              </el-select>
            </div>
            <div class="toolbar-right">
              <el-radio-group v-model="resumeTemplate" size="small" aria-label="简历导出模板风格">
                <el-radio-button value="classic">经典蓝白</el-radio-button>
                <el-radio-button value="minimal">极简黑白</el-radio-button>
                <el-radio-button value="modern">现代技术</el-radio-button>
              </el-radio-group>
              <el-button type="primary" :icon="Printer" round @click="handleExportPdf">导出高清 PDF</el-button>
              <el-button :icon="Edit" round @click="openEditDialog">编辑简历</el-button>
              <el-button :icon="Delete" type="danger" plain circle @click="handleDeleteResume"></el-button>
            </div>
          </div>

          <!-- 历史版本预览提醒条 -->
          <div v-if="isPreviewingHistory" class="version-preview-banner no-print">
            <span>🕒 当前正在预览历史版本 <strong>v{{ selectedVersionNum }}</strong>（最新为 v{{ latestVersionNum }}）</span>
            <div>
              <el-button size="small" round @click="selectedVersionNum = latestVersionNum">返回最新版</el-button>
              <el-button size="small" type="primary" round :icon="RefreshLeft" :loading="rollingBack" @click="handleRollbackVersion">
                回滚并设为最新版
              </el-button>
            </div>
          </div>

          <!-- A4 多主题高保真简历纸张 -->
          <article class="resume-paper" :class="`tpl-${resumeTemplate}`">
            <!-- 经典蓝白专属双段顶栏 -->
            <div v-if="resumeTemplate === 'classic'" class="paper-top-bar">
              <span class="bar-left"></span>
              <span class="bar-right"></span>
            </div>

            <!-- 现代技术风专属深色极客抬头横幅 -->
            <div v-if="resumeTemplate === 'modern' && !activeParsed['原始内容']" class="modern-hero-header">
              <div class="modern-hero-main">
                <div class="modern-name-row">
                  <h1 class="modern-name">{{ activeParsed['姓名'] || activeParsed.name || '个人简历' }}</h1>
                  <span v-if="activeParsed['求职意向']" class="modern-intent-pill">{{ activeParsed['求职意向'] }}</span>
                </div>
                <div class="modern-meta-grid">
                  <span v-for="(item, idx) in personalInfoPairs.filter(p => !['姓　　名', '求职意向'].includes(p.label))" :key="idx">
                    {{ item.label.replace(/　/g, '') }}：{{ item.value }}
                  </span>
                </div>
              </div>
              <div v-if="selectedResume.avatarBase64" class="modern-avatar-box">
                <img :src="selectedResume.avatarBase64" alt="个人证件照" class="portrait-img" />
              </div>
            </div>

            <div v-if="activeParsed['原始内容']" class="paper-body">
              <p class="raw-fallback">{{ activeParsed['原始内容'] }}</p>
            </div>

            <div v-else class="paper-body">
              <!-- 极简大厂黑白风专属居中姓名抬头 -->
              <header v-if="resumeTemplate === 'minimal'" class="minimal-hero-header">
                <div class="minimal-hero-main">
                  <h1 class="minimal-name">{{ activeParsed['姓名'] || activeParsed.name || '个人简历' }}</h1>
                  <p class="minimal-contact-line">
                    {{
                      personalInfoPairs
                        .filter(p => p.label !== '姓　　名')
                        .map(p => `${p.label.replace(/　/g, '')}：${p.value}`)
                        .join('  |  ')
                    }}
                  </p>
                </div>
                <div v-if="selectedResume.avatarBase64" class="minimal-avatar-box">
                  <img :src="selectedResume.avatarBase64" alt="个人证件照" class="portrait-img" />
                </div>
              </header>

              <!-- 1. 个人信息 (仅经典蓝白模板独立分节展示) -->
              <section v-if="resumeTemplate === 'classic'" class="r-section">
                <div class="r-sec-head">
                  <span class="r-sec-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                      <rect x="3" y="5" width="18" height="14" rx="2.5" />
                      <circle cx="9" cy="11" r="2" />
                      <path d="M6 16c.6-1.4 1.7-2 3-2s2.4.6 3 2M14 10h4M14 14h3" stroke-linecap="round" />
                    </svg>
                  </span>
                  <h3 class="r-sec-title">个人信息 <span>(Personal Info)</span></h3>
                </div>

                <div class="personal-layout">
                  <div class="personal-grid">
                    <div v-for="(item, idx) in personalInfoPairs" :key="idx" class="info-cell">
                      <span class="info-label">{{ item.label }}：</span>
                      <span class="info-val">{{ item.value }}</span>
                    </div>
                  </div>
                  <div v-if="selectedResume.avatarBase64" class="avatar-box">
                    <img :src="selectedResume.avatarBase64" alt="个人证件照" class="portrait-img" />
                  </div>
                </div>
              </section>

              <!-- 2. 教育背景 (Education) -->
              <section v-if="activeParsed['教育经历']?.length" class="r-section">
                <div class="r-sec-head">
                  <span class="r-sec-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                      <path d="M2 9.5L12 5l10 4.5L12 14 2 9.5Z" stroke-linejoin="round" />
                      <path d="M6 11.5V16c0 1.5 2.7 3 6 3s6-1.5 6-3v-4.5M22 9.5V15" stroke-linecap="round" />
                    </svg>
                  </span>
                  <h3 class="r-sec-title">教育背景 <span>(Education)</span></h3>
                </div>

                <div v-for="(edu, idx) in activeParsed['教育经历']" :key="'edu'+idx" class="r-entry">
                  <template v-if="typeof edu === 'string'">
                    <div class="r-entry-top"><strong>{{ edu }}</strong></div>
                  </template>
                  <template v-else>
                    <div class="r-entry-top edu-row">
                      <strong class="col-time">{{ edu['时间'] || edu.duration || '' }}</strong>
                      <strong class="col-main">{{ edu['学校'] || edu.school || '' }}</strong>
                      <strong class="col-sub">
                        {{ edu['专业'] || edu.major || '' }}{{ (edu['学历'] || edu.degree) ? `（${edu['学历'] || edu.degree}）` : '' }}
                      </strong>
                    </div>
                    <div v-if="edu['主修课程'] || edu.courses" class="r-sub-text">
                      <span class="sub-label">主修课程：</span>{{ edu['主修课程'] || edu.courses }}
                    </div>
                    <div v-if="edu['荣誉奖项'] || edu.honors" class="r-sub-text">
                      <span class="sub-label">荣誉奖项：</span>{{ edu['荣誉奖项'] || edu.honors }}
                    </div>
                  </template>
                </div>
              </section>

              <!-- 3. 工作经历 (Work Experience) -->
              <section v-if="activeParsed['工作经历']?.length" class="r-section">
                <div class="r-sec-head">
                  <span class="r-sec-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                      <rect x="3" y="7" width="18" height="13" rx="2" />
                      <path d="M9 7V5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M3 12h18" />
                    </svg>
                  </span>
                  <h3 class="r-sec-title">工作经历 <span>(Experience)</span></h3>
                </div>

                <div v-for="(work, idx) in activeParsed['工作经历']" :key="'work'+idx" class="r-entry">
                  <template v-if="typeof work === 'string'">
                    <div class="r-bullet-p">{{ work }}</div>
                  </template>
                  <template v-else>
                    <div class="r-entry-top">
                      <strong class="col-time">{{ work['时间'] || work.duration || '' }}</strong>
                      <strong class="col-main">{{ work['公司'] || work.company || '' }}</strong>
                      <strong class="col-sub">{{ work['职位'] || work['角色'] || work.role || '' }}</strong>
                    </div>
                    <div v-if="getWorkDesc(work)" class="r-bullet-p">
                      <span class="bullet-dot">●</span>
                      <div><strong>工作内容：</strong>{{ getWorkDesc(work) }}</div>
                    </div>
                  </template>
                </div>
              </section>

              <!-- 4. 项目与校园经历 (Projects & Campus) -->
              <section v-if="activeParsed['项目经历']?.length" class="r-section">
                <div class="r-sec-head">
                  <span class="r-sec-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                      <path d="M4 5.5A2.5 2.5 0 0 1 6.5 3H12v17H6.5A2.5 2.5 0 0 0 4 22V5.5Z" />
                      <path d="M20 5.5A2.5 2.5 0 0 0 17.5 3H12v17h5.5A2.5 2.5 0 0 1 20 22V5.5Z" />
                    </svg>
                  </span>
                  <h3 class="r-sec-title">项目与校园经历 <span>(Projects &amp; Campus)</span></h3>
                </div>

                <div v-for="(proj, idx) in activeParsed['项目经历']" :key="'proj'+idx" class="r-entry">
                  <template v-if="typeof proj === 'string'">
                    <div class="r-bullet-p">{{ proj }}</div>
                  </template>
                  <template v-else>
                    <div class="r-entry-top">
                      <strong class="col-time">{{ proj['时间'] || proj.duration || '' }}</strong>
                      <strong class="col-main">{{ proj['项目类型'] || proj['类型'] || proj['项目名称'] || proj.name || '' }}</strong>
                      <strong class="col-sub">{{ proj['角色'] || proj.role || '' }}</strong>
                    </div>
                    <div v-if="proj['项目类型'] || proj['类型'] || proj['项目简介']" class="r-proj-name">
                      <strong>项目：{{ proj['项目名称'] || proj.name }}</strong>
                      <span v-if="proj['项目简介']"> — {{ proj['项目简介'] }}</span>
                    </div>
                    <div v-if="getProjectDesc(proj)" class="r-bullet-p">
                      <span class="bullet-dot">●</span>
                      <div><strong>项目描述：</strong>{{ getProjectDesc(proj) }}</div>
                    </div>
                  </template>
                </div>
              </section>

              <!-- 5. 技能证书 (Skills & Certificates) -->
              <section v-if="activeParsed['技能证书']?.length || activeParsed['技能栈']?.length" class="r-section">
                <div class="r-sec-head">
                  <span class="r-sec-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                      <path d="M14.7 6.3a4 4 0 0 0-5.4 5.4l-5.3 5.3a1.5 1.5 0 0 0 2.1 2.1l5.3-5.3a4 4 0 0 0 5.4-5.4l-2.3 2.3-2.1-2.1 2.3-2.3Z" stroke-linejoin="round" />
                    </svg>
                  </span>
                  <h3 class="r-sec-title">技能证书 <span>(Skills &amp; Certificates)</span></h3>
                </div>

                <div v-if="Array.isArray(activeParsed['技能证书']) && activeParsed['技能证书'].length" class="cert-list">
                  <div v-for="(cert, i) in activeParsed['技能证书']" :key="'cert'+i" class="cert-line">
                    {{ cert }}
                  </div>
                </div>
                <div v-else-if="typeof activeParsed['技能证书'] === 'string' && activeParsed['技能证书']" class="cert-line">
                  {{ activeParsed['技能证书'] }}
                </div>

                <div v-if="activeParsed['技能栈']?.length" class="tech-stack-line">
                  <strong>核心技术栈：</strong>
                  <span>{{ activeParsed['技能栈'].map((s: any) => typeof s === 'string' ? s : JSON.stringify(s)).join(' · ') }}</span>
                </div>
              </section>

              <!-- 6. 自我评价 (Self-assessment) -->
              <section v-if="activeParsed['自我评价']" class="r-section">
                <div class="r-sec-head">
                  <span class="r-sec-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8">
                      <path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5Z" stroke-linecap="round" stroke-linejoin="round" />
                    </svg>
                  </span>
                  <h3 class="r-sec-title">自我评价 <span>(Self-assessment)</span></h3>
                </div>
                <div class="self-eval-text">{{ activeParsed['自我评价'] }}</div>
              </section>
            </div>
          </article>
        </template>

        <div v-else class="empty-detail no-print">
          <el-icon :size="48" color="#cbd5e1"><Document /></el-icon>
          <p>请在左侧选择简历查看详情</p>
        </div>
      </div>
    </div>

    <!-- 导入弹窗 -->
    <el-dialog v-model="showUploadDialog" title="导入新简历" width="500px">
      <div v-loading="uploading" element-loading-text="AI 正在全维度提取简历内容与证件照，请稍候...">
        <el-upload
          drag
          :auto-upload="true"
          :show-file-list="false"
          :http-request="handleFileUpload"
          accept=".pdf,.doc,.docx,.png,.jpg"
        >
          <el-icon :size="48" color="#3b82f6"><Upload /></el-icon>
          <div class="el-upload__text">拖拽简历文件到这里，或 <em>点击上传</em></div>
          <template #tip>
            <div class="el-upload__tip" style="margin-top:10px;text-align:center;">支持 PDF, DOC, DOCX, 图片格式（自动提取内嵌证件照）</div>
          </template>
        </el-upload>
      </div>
    </el-dialog>

    <!-- 全维度编辑简历弹窗 -->
    <el-dialog v-model="showEditDialog" title="编辑简历详细内容" width="760px" top="5vh">
      <el-form :model="editForm" label-width="88px" v-loading="editing">
        <el-tabs v-model="editTab">
          <el-tab-pane label="个人信息" name="basic">
            <el-row :gutter="14">
              <el-col :span="12"><el-form-item label="姓名"><el-input v-model="editForm['姓名']" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="出生年月"><el-input v-model="editForm['出生年月']" placeholder="如 2004.10" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="电话"><el-input v-model="editForm['联系方式']" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="邮箱"><el-input v-model="editForm['邮箱']" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="民族"><el-input v-model="editForm['民族']" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="身高"><el-input v-model="editForm['身高']" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="政治面貌"><el-input v-model="editForm['政治面貌']" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="毕业院校"><el-input v-model="editForm['毕业院校']" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="学历"><el-input v-model="editForm['学历']" /></el-form-item></el-col>
              <el-col :span="12"><el-form-item label="住址"><el-input v-model="editForm['住址']" /></el-form-item></el-col>
            </el-row>
          </el-tab-pane>

          <el-tab-pane label="教育与主修课程" name="edu">
            <div v-for="(edu, idx) in editForm['教育经历']" :key="'e'+idx" class="edit-sub-card">
              <el-row :gutter="12">
                <el-col :span="12"><el-form-item label="学校"><el-input v-model="edu['学校']" /></el-form-item></el-col>
                <el-col :span="12"><el-form-item label="时间"><el-input v-model="edu['时间']" /></el-form-item></el-col>
                <el-col :span="12"><el-form-item label="专业"><el-input v-model="edu['专业']" /></el-form-item></el-col>
                <el-col :span="12"><el-form-item label="学历"><el-input v-model="edu['学历']" /></el-form-item></el-col>
              </el-row>
              <el-form-item label="主修课程">
                <el-input v-model="edu['主修课程']" type="textarea" :rows="2" />
              </el-form-item>
            </div>
          </el-tab-pane>

          <el-tab-pane label="项目与实践经历" name="projects">
            <div style="max-height: 52vh; overflow-y: auto; padding-right: 6px;">
              <div v-for="(proj, idx) in editForm['项目经历']" :key="'p'+idx" class="edit-sub-card">
                <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:8px;">
                  <strong>项目 {{ Number(idx) + 1 }}</strong>
                  <el-button size="small" type="danger" text @click="removeProjectRow(Number(idx))">移除</el-button>
                </div>
                <el-row :gutter="12">
                  <el-col :span="12"><el-form-item label="项目名称"><el-input v-model="proj['项目名称']" /></el-form-item></el-col>
                  <el-col :span="12"><el-form-item label="起止时间"><el-input v-model="proj['时间']" /></el-form-item></el-col>
                  <el-col :span="12"><el-form-item label="项目类型"><el-input v-model="proj['项目类型']" placeholder="如 课程实践项目" /></el-form-item></el-col>
                  <el-col :span="12"><el-form-item label="担任角色"><el-input v-model="proj['角色']" placeholder="如 独立开发" /></el-form-item></el-col>
                </el-row>
                <el-form-item label="项目描述">
                  <el-input v-model="proj['项目描述']" type="textarea" :rows="4" />
                </el-form-item>
              </div>
              <el-button plain round size="small" :icon="Plus" @click="addProjectRow">新增一段项目经历</el-button>
            </div>
          </el-tab-pane>

          <el-tab-pane label="技能证书与自我评价" name="extra">
            <el-form-item label="核心技能栈">
              <el-input v-model="editForm['_技能栈文本']" type="textarea" :rows="2" placeholder="多个技能用逗号分隔" />
            </el-form-item>
            <el-form-item label="技能与证书">
              <el-input v-model="editForm['_技能证书文本']" type="textarea" :rows="4" placeholder="每行一条证书或技能说明" />
            </el-form-item>
            <el-form-item label="自我评价">
              <el-input v-model="editForm['自我评价']" type="textarea" :rows="5" />
            </el-form-item>
          </el-tab-pane>
        </el-tabs>
      </el-form>
      <template #footer>
        <el-button round @click="showEditDialog = false">取消</el-button>
        <el-button type="primary" round @click="submitEdit" :loading="editing">保存为新版本</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.boss-layout-page { height: calc(100vh - 108px); display: flex; flex-direction: column; }
.page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 18px; }
.page-header h2 { margin: 0; color: #0f172a; }

.boss-container { display: flex; gap: 20px; flex: 1; min-height: 0; }

/* 左侧列表（iOS 毛玻璃圆角风格） */
.boss-sidebar {
  width: 310px;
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
.card-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; gap: 8px; }
.job-title { font-size: 14.5px; font-weight: 600; color: #1c1c1e; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; flex: 1; min-width: 0; }
.card-tags { font-size: 12px; color: rgba(60, 60, 67, 0.68); display: flex; gap: 6px; margin-bottom: 10px; flex-wrap: wrap; align-items: center; }
.card-tags span { background: rgba(255, 255, 255, 0.85); padding: 2px 8px; border-radius: 999px; border: 0.5px solid rgba(60, 60, 67, 0.12); }
.card-time { font-size: 12px; color: #8e8e93; }

/* 右侧内容区 */
.boss-content {
  flex: 1;
  background: rgba(118, 118, 128, 0.065);
  border-radius: 24px;
  border: 0.5px solid rgba(60, 60, 67, 0.1);
  overflow-y: auto;
  padding: 20px 24px 36px;
}
.empty-detail { height: 100%; display: flex; flex-direction: column; align-items: center; justify-content: center; color: #8e8e93; }
.empty-detail p { margin-top: 16px; }

.resume-toolbar {
  max-width: 820px;
  margin: 0 auto 16px;
  background: rgba(255, 255, 255, 0.88);
  backdrop-filter: saturate(180%) blur(22px);
  -webkit-backdrop-filter: saturate(180%) blur(22px);
  border: 0.5px solid rgba(255, 255, 255, 0.9);
  border-radius: 20px;
  padding: 12px 18px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  box-shadow: var(--ios-shadow-card);
}
.toolbar-left, .toolbar-right { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.record-badge { font-size: 14px; font-weight: 600; color: #1e293b; }

.version-preview-banner {
  max-width: 820px;
  margin: 0 auto 16px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 10px 18px;
  background: #eff6ff;
  border: 1px solid #bfdbfe;
  border-radius: 14px;
  color: #1e40af;
  font-size: 13px;
}

/* ===== A4 经典商务蓝白高保真简历纸张 ===== */
.resume-paper {
  max-width: 820px;
  margin: 0 auto;
  background: #ffffff;
  border-radius: 14px;
  box-shadow: 0 12px 36px rgba(15, 23, 42, 0.08);
  overflow: hidden;
  color: #1f2937;
  font-family: "PingFang SC", "HarmonyOS Sans SC", "Microsoft YaHei UI", "Microsoft YaHei", sans-serif;
  -webkit-print-color-adjust: exact;
  print-color-adjust: exact;
}

.paper-top-bar {
  display: flex;
  gap: 10px;
  height: 18px;
}
.paper-top-bar .bar-left {
  width: 46px;
  background: #224573;
}
.paper-top-bar .bar-right {
  flex: 1;
  background: #224573;
}

.paper-body {
  padding: 24px 38px 34px;
}

.r-section {
  margin-bottom: 18px;
}
.r-section:last-child {
  margin-bottom: 0;
}

.r-sec-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.r-sec-icon {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  border: 1.6px solid #224573;
  color: #224573;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.r-sec-icon svg {
  width: 16px;
  height: 16px;
}
.r-sec-title {
  margin: 0;
  flex: 1;
  font-size: 16.5px;
  font-weight: 700;
  color: #224573;
  padding-bottom: 5px;
  border-bottom: 1.5px solid #224573;
  letter-spacing: 0.3px;
}
.r-sec-title span {
  font-size: 14.5px;
  font-weight: 700;
  margin-left: 4px;
}

/* 个人信息双列 + 右侧证件照 */
.personal-layout {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 24px;
  padding-left: 6px;
}
.personal-grid {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  row-gap: 6px;
  column-gap: 24px;
  font-size: 13.5px;
  line-height: 1.55;
}
.info-cell {
  display: flex;
  align-items: baseline;
}
.info-label {
  color: #374151;
  white-space: nowrap;
}
.info-val {
  color: #111827;
  font-weight: 500;
  word-break: break-all;
}
.avatar-box {
  width: 98px;
  flex-shrink: 0;
  border: 1px solid #d1d5db;
  padding: 2px;
  background: #ffffff;
  border-radius: 4px;
}
.portrait-img {
  display: block;
  width: 100%;
  height: auto;
  object-fit: cover;
}

/* 教育与项目条目 */
.r-entry {
  margin-bottom: 11px;
  padding-left: 6px;
}
.r-entry:last-child {
  margin-bottom: 0;
}
.r-entry-top {
  display: grid;
  grid-template-columns: 155px 1fr auto;
  gap: 12px;
  align-items: baseline;
  font-size: 13.5px;
  color: #111827;
  margin-bottom: 3px;
}
.col-time { font-weight: 700; }
.col-main { font-weight: 700; }
.col-sub { font-weight: 700; text-align: right; }

.r-proj-name {
  font-size: 13.5px;
  color: #1f2937;
  margin-bottom: 3px;
}
.r-sub-text {
  font-size: 13px;
  color: #374151;
  line-height: 1.65;
}
.sub-label {
  font-weight: 600;
  color: #1f2937;
}
.r-bullet-p {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  font-size: 13px;
  color: #1f2937;
  line-height: 1.68;
  text-align: justify;
}
.bullet-dot {
  font-size: 9px;
  line-height: 2.1;
  color: #224573;
  flex-shrink: 0;
}

/* 技能证书与自我评价 */
.cert-list {
  padding-left: 6px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.cert-line {
  font-size: 13px;
  color: #1f2937;
  line-height: 1.65;
}
.tech-stack-line {
  padding-left: 6px;
  margin-top: 6px;
  font-size: 13px;
  color: #1f2937;
  line-height: 1.65;
}
.self-eval-text {
  padding-left: 6px;
  font-size: 13px;
  color: #1f2937;
  line-height: 1.72;
  white-space: pre-line;
  text-align: justify;
}
.raw-fallback {
  white-space: pre-wrap;
  font-size: 13.5px;
  line-height: 1.7;
}

.edit-sub-card {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 14px;
  padding: 14px 16px 4px;
  margin-bottom: 12px;
}

/* ===== 模板二：极简大厂黑白 (ATS 友好风) ===== */
.resume-paper.tpl-minimal {
  color: #111827;
}
.minimal-hero-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 20px;
  padding-bottom: 14px;
  margin-bottom: 16px;
  border-bottom: 2px solid #111827;
}
.minimal-hero-main {
  flex: 1;
  text-align: center;
}
.minimal-name {
  margin: 0 0 8px;
  font-size: 26px;
  font-weight: 800;
  letter-spacing: 2px;
  color: #000000;
}
.minimal-contact-line {
  margin: 0;
  font-size: 12.5px;
  color: #374151;
  line-height: 1.65;
}
.minimal-avatar-box {
  width: 78px;
  flex-shrink: 0;
  border: 1px solid #d1d5db;
  padding: 2px;
}
.resume-paper.tpl-minimal .r-sec-icon {
  display: none;
}
.resume-paper.tpl-minimal .r-sec-title {
  color: #000000;
  border-bottom: 1.5px solid #111827;
  font-size: 15.5px;
  letter-spacing: 0.5px;
}
.resume-paper.tpl-minimal .r-sec-title span {
  color: #4b5563;
  font-weight: 500;
  font-size: 13px;
}
.resume-paper.tpl-minimal .bullet-dot {
  color: #111827;
}

/* ===== 模板三：现代紧凑技术风 (青黛极客版) ===== */
.modern-hero-header {
  background: linear-gradient(135deg, #0f172a 0%, #1e3a5f 60%, #0f766e 100%);
  color: #ffffff;
  padding: 24px 38px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24px;
}
.modern-hero-main {
  flex: 1;
}
.modern-name-row {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 10px;
}
.modern-name {
  margin: 0;
  font-size: 25px;
  font-weight: 800;
  letter-spacing: 1px;
}
.modern-intent-pill {
  padding: 3px 12px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.16);
  border: 1px solid rgba(255, 255, 255, 0.3);
  font-size: 12.5px;
  font-weight: 600;
}
.modern-meta-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 5px 20px;
  font-size: 12.5px;
  color: rgba(255, 255, 255, 0.9);
}
.modern-avatar-box {
  width: 84px;
  flex-shrink: 0;
  border-radius: 10px;
  overflow: hidden;
  border: 2px solid rgba(255, 255, 255, 0.75);
  background: #ffffff;
}
.resume-paper.tpl-modern .r-sec-icon {
  border-color: #0f766e;
  color: #0f766e;
  background: #f0fdfa;
}
.resume-paper.tpl-modern .r-sec-title {
  color: #0f766e;
  border-bottom: 1.5px solid #99f6e4;
}
.resume-paper.tpl-modern .bullet-dot {
  color: #0f766e;
}

/* ===== 纯净高保真 A4 打印专用样式 ===== */
@media print {
  @page {
    size: A4 portrait;
    margin: 8mm 10mm;
  }
  .no-print {
    display: none !important;
  }
  .boss-layout-page,
  .boss-container,
  .boss-content {
    height: auto !important;
    overflow: visible !important;
    background: #ffffff !important;
    border: none !important;
    border-radius: 0 !important;
    padding: 0 !important;
    margin: 0 !important;
    display: block !important;
  }
  .resume-paper {
    max-width: 100% !important;
    width: 100% !important;
    box-shadow: none !important;
    border-radius: 0 !important;
    margin: 0 !important;
    -webkit-print-color-adjust: exact !important;
    print-color-adjust: exact !important;
  }
  .paper-body {
    padding: 16px 12px 0 !important;
  }
  .r-section {
    margin-bottom: 13px !important;
  }
  .r-entry {
    break-inside: avoid;
    page-break-inside: avoid;
    margin-bottom: 8px !important;
  }
}
</style>
