<script setup lang="ts">
import { ref, onMounted } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { RefreshLeft, Check } from '@element-plus/icons-vue';
import { getAdminPrompts, updateAdminPrompts, resetAdminPrompts } from '../../api/admin';
import type { PromptConfig } from '../../api/admin';

const loading = ref(true);
const saving = ref(false);
const activeTab = ref('interview_gen');

const form = ref<PromptConfig>({
  interviewGeneratePrompt: '',
  interviewEvaluatePrompt: '',
  resumeRevisionPrompt: '',
  jobParsePrompt: '',
  temperature: 0.7
});

const fetchPrompts = async () => {
  loading.value = true;
  try {
    const res = await getAdminPrompts();
    form.value = res;
  } catch (error: any) {
    ElMessage.error(error.message || '获取 AI 策略配置失败');
  } finally {
    loading.value = false;
  }
};

onMounted(() => {
  fetchPrompts();
});

const handleSave = async () => {
  saving.value = true;
  try {
    await updateAdminPrompts(form.value);
    ElMessage.success('AI 策略与人设配置已保存，全站秒级热更新生效！');
  } catch (error: any) {
    ElMessage.error(error.message || '保存失败');
  } finally {
    saving.value = false;
  }
};

const handleReset = () => {
  ElMessageBox.confirm(
    '确定要将所有场景的 Prompt 模板与模型参数恢复为出厂内置默认值吗？未保存的自定义修改将丢失。',
    '恢复出厂预设确认',
    {
      confirmButtonText: '恢复默认',
      cancelButtonText: '取消',
      type: 'warning',
      roundButton: true
    }
  ).then(async () => {
    loading.value = true;
    try {
      await resetAdminPrompts();
      ElMessage.success('已恢复系统出厂内置预设模板！');
      await fetchPrompts();
    } catch (e: any) {
      ElMessage.error(e.message || '重置失败');
    } finally {
      loading.value = false;
    }
  }).catch(() => {});
};
</script>

<template>
  <div class="admin-prompts-page" v-loading="loading">
    <!-- 顶部标题 -->
    <div class="page-header">
      <div>
        <div class="header-badge">
          <span class="badge-sparkle">✨</span>
          <span>AI ENGINE · 策略调优</span>
        </div>
        <h1>AI 策略与人设配置中心</h1>
        <p class="subtitle">热加载调试全站智能体出题逻辑、面试教练评分准则与简历诊断策略，变更秒级生效</p>
      </div>

      <div class="header-actions">
        <el-button :icon="RefreshLeft" round @click="handleReset" class="reset-btn">
          恢复出厂默认
        </el-button>
        <el-button type="primary" :icon="Check" round :loading="saving" @click="handleSave" class="save-btn">
          保存并立即生效
        </el-button>
      </div>
    </div>

    <!-- 模型参数控制条 (iOS 胶囊卡片) -->
    <div class="param-card">
      <div class="param-info">
        <div class="param-title">
          <span class="param-icon">🌡️</span>
          <strong>模型推理温度 (Temperature)</strong>
        </div>
        <span class="param-desc">数值越低回答越严谨专业、结构稳定；数值越高创意发散度越强，适合丰富项目描述（推荐 0.5 - 0.7）。</span>
      </div>
      <div class="param-slider-wrap">
        <el-slider 
          v-model="form.temperature" 
          :min="0.1" 
          :max="1.0" 
          :step="0.05" 
          show-input 
          class="ios-slider"
        />
      </div>
    </div>

    <!-- 核心场景 Tab 选择器 -->
    <div class="tabs-nav-card">
      <el-radio-group v-model="activeTab" class="ios-tabs">
        <el-radio-button label="interview_gen">
          <span>💻 模拟面试出题人设</span>
        </el-radio-button>
        <el-radio-button label="interview_eval">
          <span>🎯 作答点评与评分准则</span>
        </el-radio-button>
        <el-radio-button label="resume_rev">
          <span>📄 简历匹配与优化策略</span>
        </el-radio-button>
        <el-radio-button label="job_parse">
          <span>📋 目标岗位 JD 结构化提取</span>
        </el-radio-button>
      </el-radio-group>
    </div>

    <!-- 场景一：模拟面试出题人设 -->
    <div v-show="activeTab === 'interview_gen'" class="prompt-editor-card">
      <div class="editor-header">
        <div class="scene-title">
          <h3>面试官人设与出题引导 Prompt</h3>
          <span class="scene-desc">控制 AI 面试官的专业层级、提问覆盖维度及多题目的出题严谨度</span>
        </div>
        <div class="slot-tags">
          <span class="slot-label">支持的动态插槽：</span>
          <el-tag size="small" type="info" round class="slot-tag">{questionCount}</el-tag>
          <el-tag size="small" type="info" round class="slot-tag">{difficulty}</el-tag>
          <el-tag size="small" type="info" round class="slot-tag">{jobName}</el-tag>
          <el-tag size="small" type="info" round class="slot-tag">{snapshot}</el-tag>
        </div>
      </div>
      <el-input
        v-model="form.interviewGeneratePrompt"
        type="textarea"
        :rows="12"
        placeholder="请输入面试官出题提示词模板..."
        class="ios-textarea"
      />
      <div class="editor-footer">
        <span class="tip-text">⚠️ 提示：必须保留要求大模型返回 <code>{"questions": [{"question": "...", "category": "...", "rubric": "..."}]}</code> 的结构约定。</span>
      </div>
    </div>

    <!-- 场景二：作答点评与评分准则 -->
    <div v-show="activeTab === 'interview_eval'" class="prompt-editor-card">
      <div class="editor-header">
        <div class="scene-title">
          <h3>面试教练点评与评分准则 Prompt</h3>
          <span class="scene-desc">控制评分苛刻度、答题亮点剖析、改进指导以及参考示范回答的风格</span>
        </div>
        <div class="slot-tags">
          <span class="slot-label">支持的动态插槽：</span>
          <el-tag size="small" type="info" round class="slot-tag">{difficulty}</el-tag>
          <el-tag size="small" type="info" round class="slot-tag">{question}</el-tag>
          <el-tag size="small" type="info" round class="slot-tag">{answer}</el-tag>
        </div>
      </div>
      <el-input
        v-model="form.interviewEvaluatePrompt"
        type="textarea"
        :rows="12"
        placeholder="请输入教练点评与评分提示词模板..."
        class="ios-textarea"
      />
      <div class="editor-footer">
        <span class="tip-text">⚠️ 提示：评分需包含 <code>score (0-100)</code>、<code>strengths</code>、<code>improvements</code> 和 <code>sampleAnswer</code> 字段。</span>
      </div>
    </div>

    <!-- 场景三：简历匹配与优化策略 -->
    <div v-show="activeTab === 'resume_rev'" class="prompt-editor-card">
      <div class="editor-header">
        <div class="scene-title">
          <h3>简历深度匹配与修改建议 Prompt</h3>
          <span class="scene-desc">控制 AI 对候选人原始简历对比目标 JD 时的诊断标准与改写润色力度</span>
        </div>
        <div class="slot-tags">
          <span class="slot-label">支持的动态插槽：</span>
          <el-tag size="small" type="info" round class="slot-tag">{resumeJson}</el-tag>
          <el-tag size="small" type="info" round class="slot-tag">{jobJdJson}</el-tag>
        </div>
      </div>
      <el-input
        v-model="form.resumeRevisionPrompt"
        type="textarea"
        :rows="12"
        placeholder="请输入简历对比与改写提示词模板..."
        class="ios-textarea"
      />
      <div class="editor-footer">
        <span class="tip-text">⚠️ 提示：必须返回包含 <code>matchScore</code>、<code>missingKeywords</code>、<code>suggestions</code> 以及优化后的 <code>revisedResumeJson</code>。</span>
      </div>
    </div>

    <!-- 场景四：目标岗位 JD 结构化提取 -->
    <div v-show="activeTab === 'job_parse'" class="prompt-editor-card">
      <div class="editor-header">
        <div class="scene-title">
          <h3>目标岗位 JD 拆解与画像提取 Prompt</h3>
          <span class="scene-desc">控制对招聘文本和图片 OCR 文本的自然语言结构化提取逻辑</span>
        </div>
        <div class="slot-tags">
          <span class="slot-label">支持的动态插槽：</span>
          <el-tag size="small" type="info" round class="slot-tag">{rawContent}</el-tag>
        </div>
      </div>
      <el-input
        v-model="form.jobParsePrompt"
        type="textarea"
        :rows="12"
        placeholder="请输入岗位解析提示词模板..."
        class="ios-textarea"
      />
      <div class="editor-footer">
        <span class="tip-text">⚠️ 提示：请确保输出包含岗位名称、核心技能、隐性要求、职位描述等准确 JSON 键。</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.admin-prompts-page {
  padding: 8px 12px 30px;
}

.page-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  margin-bottom: 24px;
}

.header-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: rgba(139, 92, 246, 0.08);
  color: #7c3aed;
  padding: 4px 10px;
  border-radius: 9999px;
  font-size: 12px;
  font-weight: 600;
  margin-bottom: 8px;
}

.badge-sparkle {
  font-size: 13px;
}

.page-header h1 {
  font-size: 26px;
  font-weight: 700;
  color: #0f172a;
  margin: 0 0 6px;
  letter-spacing: -0.02em;
}

.subtitle {
  color: #64748b;
  font-size: 14px;
  margin: 0;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.reset-btn {
  border: 1px solid rgba(0, 0, 0, 0.08);
  background: #ffffff;
}

.save-btn {
  box-shadow: 0 4px 14px rgba(59, 130, 246, 0.35);
  font-weight: 600;
}

/* 参数控制条 */
.param-card {
  background: #ffffff;
  border-radius: 20px;
  padding: 18px 24px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.02);
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
  gap: 24px;
}

.param-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.param-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  color: #0f172a;
}

.param-desc {
  font-size: 13px;
  color: #64748b;
}

.param-slider-wrap {
  width: 280px;
  flex-shrink: 0;
}

/* Tab 切换条 */
.tabs-nav-card {
  margin-bottom: 16px;
}

.ios-tabs :deep(.el-radio-button__inner) {
  border-radius: 9999px;
  margin: 0 4px;
  border: none;
  background: #f1f5f9;
  color: #475569;
  font-size: 13px;
  font-weight: 500;
  padding: 10px 18px;
  transition: all 0.2s;
}

.ios-tabs :deep(.el-radio-button__original-radio:checked + .el-radio-button__inner) {
  background: #0f172a;
  color: #ffffff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.15);
}

/* 编辑卡片 */
.prompt-editor-card {
  background: #ffffff;
  border-radius: 20px;
  padding: 24px;
  border: 1px solid rgba(0, 0, 0, 0.05);
  box-shadow: 0 4px 20px rgba(0, 0, 0, 0.03);
}

.editor-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 18px;
  flex-wrap: wrap;
  gap: 12px;
}

.scene-title h3 {
  font-size: 17px;
  font-weight: 700;
  color: #0f172a;
  margin: 0 0 4px;
}

.scene-desc {
  font-size: 13px;
  color: #64748b;
}

.slot-tags {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.slot-label {
  font-size: 12px;
  color: #94a3b8;
}

.slot-tag {
  font-family: monospace;
  font-weight: 600;
  background: #f8fafc;
  color: #3b82f6;
  border: 1px solid rgba(59, 130, 246, 0.15);
}

.ios-textarea :deep(.el-textarea__inner) {
  border-radius: 14px;
  font-family: 'Fira Code', 'JetBrains Mono', Consolas, monospace;
  font-size: 13px;
  line-height: 1.6;
  background: #f8fafc;
  border: 1px solid rgba(0, 0, 0, 0.08);
  padding: 16px;
  color: #1e293b;
  transition: all 0.2s;
}

.ios-textarea :deep(.el-textarea__inner:focus) {
  background: #ffffff;
  border-color: #7c3aed;
  box-shadow: 0 0 0 3px rgba(124, 58, 237, 0.1);
}

.editor-footer {
  margin-top: 14px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.tip-text {
  font-size: 12px;
  color: #94a3b8;
}

.tip-text code {
  background: #f1f5f9;
  padding: 2px 6px;
  border-radius: 4px;
  color: #475569;
}

@media (max-width: 900px) {
  .param-card {
    flex-direction: column;
    align-items: stretch;
  }
  .param-slider-wrap {
    width: 100%;
  }
}
</style>
