<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { ArrowLeft, ArrowRight, Check, RefreshLeft } from '@element-plus/icons-vue';
import request from '../utils/request';

export interface PersonaOption {
  code: string;
  name: string;
  icon: string;
  brief: string;
}

const PERSONA_OPTIONS: PersonaOption[] = [
  { code: 'MENTOR', name: '温和引导型', icon: '🌱', brief: '循序渐进启发提问，侧重鼓励与热身' },
  { code: 'STANDARD', name: '标准技术型', icon: '💻', brief: '对标大厂一二面，均衡考察基础与项目' },
  { code: 'STRESS', name: '高压深挖型', icon: '🔥', brief: '直击底层原理与高并发边界，评分严苛' },
  { code: 'DIRECTOR', name: '业务全局型', icon: '🧭', brief: '终面视角，侧重架构权衡与业务落地' }
];

// 模块级共享状态：确保准备态与对话态多实例间实时同步
const sharedPersona = ref('STANDARD');
const sharedTemperature = ref(0.7);
const initialized = ref(false);

const props = withDefaults(
  defineProps<{
    disabled?: boolean;
    placement?: 'top' | 'bottom';
  }>(),
  {
    disabled: false,
    placement: 'top'
  }
);

const rootRef = ref<HTMLElement | null>(null);
const trackRef = ref<HTMLElement | null>(null);
const open = ref(false);
const viewMode = ref<'slider' | 'persona'>('slider');
const saving = ref(false);
const resetting = ref(false);
const dragging = ref(false);

const MIN_TEMP = 0.1;
const MAX_TEMP = 1.0;
const STEP = 0.05;
const STOP_MARKS = [0.1, 0.4, 0.7, 1.0];

const currentPersona = computed(
  () => PERSONA_OPTIONS.find(p => p.code === sharedPersona.value) || PERSONA_OPTIONS[1]!
);

const temperatureLabel = computed(() => {
  const t = sharedTemperature.value;
  if (t <= 0.35) return '严谨';
  if (t <= 0.6) return '稳健';
  if (t <= 0.85) return '均衡';
  return '发散';
});

const ratio = computed(() => {
  const clamped = Math.max(MIN_TEMP, Math.min(MAX_TEMP, sharedTemperature.value));
  return (clamped - MIN_TEMP) / (MAX_TEMP - MIN_TEMP);
});

const fillStyle = computed(() => {
  const r = ratio.value;
  return {
    width: `calc(38px + (100% - 38px) * ${r.toFixed(4)})`
  };
});

const thumbStyle = computed(() => {
  const r = ratio.value;
  return {
    left: `calc(2px + (100% - 38px) * ${r.toFixed(4)})`
  };
});

function markPercent(val: number) {
  return ((val - MIN_TEMP) / (MAX_TEMP - MIN_TEMP)) * 100;
}

async function fetchStrategy() {
  try {
    const res: any = await request.get('/api/ai/my-strategy');
    if (res) {
      if (typeof res.persona === 'string') sharedPersona.value = res.persona;
      if (typeof res.temperature === 'number') {
        sharedTemperature.value = Math.round(res.temperature * 20) / 20;
      }
    }
    initialized.value = true;
  } catch {
    // 保持本地默认值兜底
  }
}

async function persistStrategy(toastText?: string) {
  saving.value = true;
  try {
    await request.post('/api/ai/my-strategy', {
      persona: sharedPersona.value,
      temperature: Number(sharedTemperature.value.toFixed(2))
    });
    if (toastText) {
      ElMessage.success(toastText);
    }
  } catch {
    // 拦截器已统一提示
  } finally {
    saving.value = false;
  }
}

async function selectPersona(code: string) {
  if (sharedPersona.value === code) {
    viewMode.value = 'slider';
    return;
  }
  sharedPersona.value = code;
  const target = PERSONA_OPTIONS.find(p => p.code === code);
  await persistStrategy(`已切换为「${target?.name || code}」，下一轮交互即刻生效`);
  setTimeout(() => {
    viewMode.value = 'slider';
  }, 150);
}

async function handleReset() {
  if (resetting.value || saving.value) return;
  resetting.value = true;
  try {
    await request.post('/api/ai/my-strategy/reset');
    sharedPersona.value = 'STANDARD';
    sharedTemperature.value = 0.7;
    ElMessage.success('已恢复默认（标准技术型 · 0.70）');
  } catch {
    // 拦截器已统一提示
  } finally {
    resetting.value = false;
  }
}

function updateFromClientX(clientX: number) {
  const el = trackRef.value;
  if (!el) return;
  const rect = el.getBoundingClientRect();
  const pad = 19; // 圆球半径，确保首尾平滑对齐胶囊两端
  const usable = Math.max(1, rect.width - pad * 2);
  const pct = Math.max(0, Math.min(1, (clientX - rect.left - pad) / usable));
  const raw = MIN_TEMP + pct * (MAX_TEMP - MIN_TEMP);
  const snapped = Math.round(raw / STEP) * STEP;
  sharedTemperature.value = Number(Math.max(MIN_TEMP, Math.min(MAX_TEMP, snapped)).toFixed(2));
}

function onTrackPointerDown(e: PointerEvent) {
  if (props.disabled) return;
  const el = trackRef.value;
  if (!el) return;
  dragging.value = true;
  el.setPointerCapture(e.pointerId);
  updateFromClientX(e.clientX);
}

function onTrackPointerMove(e: PointerEvent) {
  if (!dragging.value) return;
  updateFromClientX(e.clientX);
}

async function onTrackPointerUp(e: PointerEvent) {
  if (!dragging.value) return;
  dragging.value = false;
  const el = trackRef.value;
  if (el && el.hasPointerCapture(e.pointerId)) {
    el.releasePointerCapture(e.pointerId);
  }
  await persistStrategy(`模型温度已调整为 ${sharedTemperature.value.toFixed(2)}（${temperatureLabel.value}）`);
}

function toggleOpen() {
  if (props.disabled) return;
  open.value = !open.value;
  if (open.value) {
    viewMode.value = 'slider';
    if (!initialized.value) fetchStrategy();
  }
}

function handleOutsidePointerDown(e: PointerEvent) {
  if (!open.value || !rootRef.value) return;
  if (!rootRef.value.contains(e.target as Node)) {
    open.value = false;
  }
}

onMounted(() => {
  if (!initialized.value) fetchStrategy();
  window.addEventListener('pointerdown', handleOutsidePointerDown);
});

onBeforeUnmount(() => {
  window.removeEventListener('pointerdown', handleOutsidePointerDown);
});
</script>

<template>
  <div ref="rootRef" class="strategy-popover-root">
    <!-- 触发胶囊（参考图 4 右上角紧贴发送钮的极简浅灰胶囊） -->
    <button
      type="button"
      class="strategy-trigger-pill"
      :class="{ active: open }"
      :disabled="disabled"
      title="点击切换面试官人设与模型推理温度"
      @click="toggleOpen"
    >
      <span class="trigger-name">{{ currentPersona.name }}</span>
      <span class="trigger-sep">·</span>
      <span class="trigger-temp">{{ temperatureLabel }} {{ sharedTemperature.toFixed(2) }}</span>
    </button>

    <!-- 弹出式 Apple 毛玻璃浮层 -->
    <transition name="ios-popover-spring">
      <div
        v-if="open"
        class="strategy-floating-panel"
        :class="placement === 'bottom' ? 'place-bottom' : 'place-top'"
        role="dialog"
        aria-label="面试官人设与模型温度调节"
      >
        <transition name="panel-flip" mode="out-in">
          <!-- 视图 1：图 4 风格温度粗胶囊滑块 + 快捷人设入口 -->
          <div v-if="viewMode === 'slider'" key="slider" class="slider-view">
            <button
              type="button"
              class="reset-icon-btn"
              :class="{ spinning: resetting }"
              title="恢复默认（标准技术型 · 0.70）"
              @click="handleReset"
            >
              <el-icon :size="16"><RefreshLeft /></el-icon>
            </button>

            <button type="button" class="hero-switch-trigger" @click="viewMode = 'persona'">
              <div class="hero-temp-row">
                <span class="hero-temp-text">{{ temperatureLabel }} {{ sharedTemperature.toFixed(2) }}</span>
                <el-icon class="hero-chevron"><ArrowRight /></el-icon>
              </div>
              <div class="hero-persona-sub">
                <span>{{ currentPersona.icon }}</span>
                <span>{{ currentPersona.name }}</span>
              </div>
            </button>

            <!-- 100% 复刻图 4 的 Apple 粗胶囊刻度温度滑块 -->
            <div
              ref="trackRef"
              class="pill-slider-track"
              :class="{ dragging }"
              role="slider"
              :aria-valuemin="MIN_TEMP"
              :aria-valuemax="MAX_TEMP"
              :aria-valuenow="sharedTemperature"
              aria-label="模型推理温度"
              @pointerdown="onTrackPointerDown"
              @pointermove="onTrackPointerMove"
              @pointerup="onTrackPointerUp"
              @pointercancel="onTrackPointerUp"
            >
              <div class="pill-slider-fill" :style="fillStyle"></div>

              <!-- 槽内 4 颗极简刻度圆点 -->
              <span
                v-for="mark in STOP_MARKS"
                :key="mark"
                class="pill-stop-dot"
                :class="{ 'in-fill': mark <= sharedTemperature }"
                :style="{ left: `calc(19px + (100% - 38px) * ${markPercent(mark) / 100})` }"
              ></span>

              <!-- 立体纯白大圆球滑块 -->
              <div class="pill-slider-thumb" :style="thumbStyle"></div>
            </div>

            <div class="slider-scale-labels">
              <span>严谨 0.1</span>
              <span>均衡 0.7</span>
              <span>发散 1.0</span>
            </div>
          </div>

          <!-- 视图 2：图 3 风格极简人设选择列表 -->
          <div v-else key="persona" class="persona-view">
            <div class="persona-list-header">
              <button type="button" class="back-btn" aria-label="返回温度调节" @click="viewMode = 'slider'">
                <el-icon :size="15"><ArrowLeft /></el-icon>
              </button>
              <span class="list-main-title">选择面试官人设</span>
            </div>
            <div class="list-sub-caption">实时切换风格，下一轮提问与点评生效</div>

            <div class="persona-list-items">
              <button
                v-for="item in PERSONA_OPTIONS"
                :key="item.code"
                type="button"
                class="persona-option-row"
                :class="{ selected: item.code === sharedPersona }"
                @click="selectPersona(item.code)"
              >
                <div class="option-left">
                  <div class="option-title-line">
                    <span class="option-emoji">{{ item.icon }}</span>
                    <span class="option-name">{{ item.name }}</span>
                  </div>
                  <span class="option-brief">{{ item.brief }}</span>
                </div>
                <el-icon v-if="item.code === sharedPersona" class="option-check" :size="17"><Check /></el-icon>
              </button>
            </div>
          </div>
        </transition>
      </div>
    </transition>
  </div>
</template>

<style scoped>
.strategy-popover-root {
  position: relative;
  display: inline-flex;
  align-items: center;
}

/* 触发浅灰磨砂胶囊（复刻图 4 右上角胶囊） */
.strategy-trigger-pill {
  height: 36px;
  padding: 0 14px;
  border-radius: 999px;
  border: 0.5px solid transparent;
  background: rgba(118, 118, 128, 0.1);
  color: rgba(60, 60, 67, 0.78);
  font-size: 13px;
  font-weight: 550;
  letter-spacing: -0.01em;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  cursor: pointer;
  white-space: nowrap;
  user-select: none;
  transition: transform 0.28s var(--ios-spring-bouncy), background-color 0.2s ease, color 0.2s ease;
}
.strategy-trigger-pill:hover:not(:disabled) {
  background: rgba(118, 118, 128, 0.16);
  color: #1c1c1e;
}
.strategy-trigger-pill:active:not(:disabled) {
  transform: scale(0.94);
}
.strategy-trigger-pill.active {
  background: rgba(0, 122, 255, 0.12);
  border-color: rgba(0, 122, 255, 0.24);
  color: var(--ios-blue);
}
.strategy-trigger-pill:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.trigger-sep {
  opacity: 0.45;
}
.trigger-temp {
  font-variant-numeric: tabular-nums;
}

/* 悬浮毛玻璃圆角卡片 */
.strategy-floating-panel {
  position: absolute;
  right: 0;
  width: 294px;
  z-index: 2200;
  border-radius: 26px;
  background: rgba(255, 255, 255, 0.94);
  backdrop-filter: saturate(200%) blur(30px);
  -webkit-backdrop-filter: saturate(200%) blur(30px);
  border: 0.5px solid rgba(60, 60, 67, 0.14);
  box-shadow: 0 18px 46px rgba(0, 0, 0, 0.14), 0 2px 8px rgba(0, 0, 0, 0.05);
  overflow: hidden;
}
.strategy-floating-panel.place-top {
  bottom: calc(100% + 12px);
  transform-origin: bottom right;
}
.strategy-floating-panel.place-bottom {
  top: calc(100% + 10px);
  transform-origin: top right;
}

/* ===== 视图 1：图 4 风格滑块面板 ===== */
.slider-view {
  position: relative;
  padding: 18px 20px 16px;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.reset-icon-btn {
  position: absolute;
  top: 14px;
  right: 14px;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: none;
  background: transparent;
  color: rgba(60, 60, 67, 0.56);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: transform 0.28s var(--ios-spring-bouncy), background-color 0.2s ease, color 0.2s ease;
}
.reset-icon-btn:hover {
  background: rgba(118, 118, 128, 0.1);
  color: #1c1c1e;
}
.reset-icon-btn:active {
  transform: scale(0.88);
}
.reset-icon-btn.spinning {
  animation: spinOnce 0.5s ease;
}
@keyframes spinOnce {
  from { transform: rotate(0deg); }
  to { transform: rotate(-360deg); }
}

.hero-switch-trigger {
  border: none;
  background: transparent;
  padding: 4px 14px 6px;
  border-radius: 14px;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  margin-bottom: 16px;
  transition: background-color 0.2s ease, transform 0.24s var(--ios-spring-bouncy);
}
.hero-switch-trigger:hover {
  background: rgba(118, 118, 128, 0.08);
}
.hero-switch-trigger:active {
  transform: scale(0.96);
}

.hero-temp-row {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}
.hero-temp-text {
  font-size: 20px;
  font-weight: 700;
  color: var(--ios-blue);
  letter-spacing: -0.02em;
  font-variant-numeric: tabular-nums;
}
.hero-chevron {
  font-size: 16px;
  color: rgba(60, 60, 67, 0.45);
}
.hero-persona-sub {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 14px;
  font-weight: 500;
  color: rgba(60, 60, 67, 0.72);
}

/* Apple 粗胶囊刻度滑块（100% 还原图 4） */
.pill-slider-track {
  position: relative;
  width: 100%;
  height: 38px;
  border-radius: 999px;
  background: rgba(118, 118, 128, 0.16);
  cursor: pointer;
  touch-action: none;
  user-select: none;
  overflow: visible;
}
.pill-slider-fill {
  position: absolute;
  left: 0;
  top: 0;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #1b86ff 0%, #007aff 100%);
  pointer-events: none;
  transition: width 0.08s ease-out;
}
.pill-slider-track.dragging .pill-slider-fill,
.pill-slider-track.dragging .pill-slider-thumb {
  transition: none;
}

.pill-stop-dot {
  position: absolute;
  top: 50%;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  transform: translate(-50%, -50%);
  background: rgba(60, 60, 67, 0.28);
  pointer-events: none;
  z-index: 1;
}
.pill-stop-dot.in-fill {
  background: rgba(255, 255, 255, 0.48);
}

.pill-slider-thumb {
  position: absolute;
  top: 2px;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: #ffffff;
  box-shadow: 0 3px 10px rgba(0, 0, 0, 0.16), 0 1px 3px rgba(0, 0, 0, 0.08);
  z-index: 2;
  pointer-events: none;
  transition: left 0.08s ease-out, transform 0.22s var(--ios-spring-bouncy);
}
.pill-slider-track.dragging .pill-slider-thumb {
  transform: scale(1.07);
}

.slider-scale-labels {
  width: 100%;
  display: flex;
  justify-content: space-between;
  margin-top: 8px;
  padding: 0 4px;
  font-size: 11px;
  color: rgba(60, 60, 67, 0.48);
  font-weight: 500;
}

/* ===== 视图 2：图 3 风格极简人设列表 ===== */
.persona-view {
  padding: 12px 10px 10px;
}
.persona-list-header {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 2px 6px 4px;
}
.back-btn {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  border: none;
  background: rgba(118, 118, 128, 0.1);
  color: #1c1c1e;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: transform 0.22s var(--ios-spring-bouncy), background-color 0.2s ease;
}
.back-btn:hover {
  background: rgba(118, 118, 128, 0.18);
}
.back-btn:active {
  transform: scale(0.9);
}
.list-main-title {
  font-size: 15px;
  font-weight: 650;
  color: #1c1c1e;
}
.list-sub-caption {
  padding: 2px 10px 8px;
  font-size: 11.5px;
  color: rgba(60, 60, 67, 0.5);
}

.persona-list-items {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.persona-option-row {
  width: 100%;
  border: none;
  background: transparent;
  border-radius: 14px;
  padding: 10px 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  text-align: left;
  cursor: pointer;
  transition: background-color 0.18s ease, transform 0.22s var(--ios-spring-bouncy);
}
.persona-option-row:hover {
  background: rgba(118, 118, 128, 0.1);
}
.persona-option-row:active {
  transform: scale(0.975);
}
.persona-option-row.selected {
  background: rgba(0, 122, 255, 0.08);
}
.option-left {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.option-title-line {
  display: flex;
  align-items: center;
  gap: 7px;
}
.option-emoji {
  font-size: 14px;
}
.option-name {
  font-size: 14px;
  font-weight: 600;
  color: #1c1c1e;
}
.option-brief {
  font-size: 11.5px;
  color: rgba(60, 60, 67, 0.56);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.option-check {
  color: #1c1c1e;
  flex-shrink: 0;
}

/* 弹簧浮层进出场动画 */
.ios-popover-spring-enter-active {
  transition: opacity 0.24s var(--ios-spring), transform 0.34s var(--ios-spring-bouncy);
}
.ios-popover-spring-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}
.ios-popover-spring-enter-from,
.ios-popover-spring-leave-to {
  opacity: 0;
  transform: translateY(8px) scale(0.92);
}

/* 浮层内双视图丝滑切换动画 */
.panel-flip-enter-active {
  transition: opacity 0.22s var(--ios-spring), transform 0.26s var(--ios-spring);
}
.panel-flip-leave-active {
  transition: opacity 0.12s ease, transform 0.12s ease;
}
.panel-flip-enter-from {
  opacity: 0;
  transform: translateX(10px);
}
.panel-flip-leave-to {
  opacity: 0;
  transform: translateX(-10px);
}
</style>
