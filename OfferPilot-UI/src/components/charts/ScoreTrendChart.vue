<script setup lang="ts">
import { computed, ref } from 'vue';

export interface TrendPoint {
  id: number;
  label: string;
  dateText: string;
  score: number;
}

const props = defineProps<{
  points: TrendPoint[];
  activeId?: number;
}>();

const emit = defineEmits<{
  (e: 'select', id: number): void;
}>();

const hovered = ref<number | null>(null);

const width = 640;
const height = 185;
const padLeft = 38;
const padRight = 24;
const padTop = 22;
const padBottom = 34;

const plotW = width - padLeft - padRight;
const plotH = height - padTop - padBottom;

function yForScore(score: number) {
  const clamped = Math.max(0, Math.min(100, score));
  return Number((padTop + plotH * (1 - clamped / 100)).toFixed(2));
}

const coords = computed(() => {
  const list = props.points || [];
  if (!list.length) return [];
  return list.map((pt, idx) => {
    const x =
      list.length === 1
        ? padLeft + plotW / 2
        : Number((padLeft + (idx / (list.length - 1)) * plotW).toFixed(2));
    const y = yForScore(pt.score);
    return { ...pt, x, y };
  });
});

// 生成平滑三次贝塞尔曲线路径
const smoothLinePath = computed(() => {
  const pts = coords.value;
  if (pts.length === 0) return '';
  if (pts.length === 1) {
    const p = pts[0]!;
    return `M ${padLeft} ${p.y} L ${width - padRight} ${p.y}`;
  }
  let d = `M ${pts[0]!.x} ${pts[0]!.y}`;
  for (let i = 0; i < pts.length - 1; i++) {
    const curr = pts[i]!;
    const next = pts[i + 1]!;
    const cpx = Number(((curr.x + next.x) / 2).toFixed(2));
    d += ` C ${cpx} ${curr.y}, ${cpx} ${next.y}, ${next.x} ${next.y}`;
  }
  return d;
});

const areaPath = computed(() => {
  const pts = coords.value;
  if (pts.length < 2) return '';
  const base = padTop + plotH;
  return `${smoothLinePath.value} L ${pts[pts.length - 1]!.x} ${base} L ${pts[0]!.x} ${base} Z`;
});

const activeTooltip = computed(() => {
  if (hovered.value === null) return null;
  return coords.value[hovered.value] || null;
});
</script>

<template>
  <div class="ios-trend-wrap">
    <div v-if="!coords.length" class="trend-empty">
      完成第一场模拟面试后，这里将自动绘制你的得分成长曲线
    </div>

    <div v-else class="trend-canvas">
      <svg :viewBox="`0 0 ${width} ${height}`" class="trend-svg" role="img" aria-label="历次模拟面试得分趋势图">
        <defs>
          <linearGradient id="offerpilotTrendArea" x1="0%" y1="0%" x2="0%" y2="100%">
            <stop offset="0%" stop-color="#3b82f6" stop-opacity="0.26" />
            <stop offset="100%" stop-color="#3b82f6" stop-opacity="0.01" />
          </linearGradient>
        </defs>

        <!-- 参考刻度线 -->
        <g v-for="mark in [100, 80, 60, 40]" :key="mark">
          <line
            :x1="padLeft"
            :x2="width - padRight"
            :y1="yForScore(mark)"
            :y2="yForScore(mark)"
            class="ref-line"
            :class="{ highlight: mark === 80 }"
          />
          <text :x="padLeft - 8" :y="yForScore(mark) + 4" text-anchor="end" class="axis-num">
            {{ mark }}
          </text>
        </g>

        <!-- 渐变面积与平滑曲线 -->
        <path v-if="areaPath" :d="areaPath" fill="url(#offerpilotTrendArea)" />
        <path :d="smoothLinePath" class="trend-line" />

        <!-- 数据圆点 -->
        <g
          v-for="(pt, idx) in coords"
          :key="pt.id"
          class="node-group"
          @mouseenter="hovered = idx"
          @mouseleave="hovered = null"
          @click="emit('select', pt.id)"
        >
          <circle
            :cx="pt.x"
            :cy="pt.y"
            :r="hovered === idx || activeId === pt.id ? 7 : 5"
            class="node-dot"
            :class="{ selected: activeId === pt.id }"
          />
          <text :x="pt.x" :y="pt.y - 11" text-anchor="middle" class="node-score">
            {{ pt.score }}
          </text>
          <text :x="pt.x" :y="height - 10" text-anchor="middle" class="node-date">
            {{ pt.dateText }}
          </text>
        </g>
      </svg>

      <div v-if="activeTooltip" class="floating-pill-tip">
        <strong>{{ activeTooltip.label }}</strong>
        <span>{{ activeTooltip.dateText }} · 得分 {{ activeTooltip.score }} 分（点击查看报告）</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.ios-trend-wrap {
  width: 100%;
}
.trend-empty {
  padding: 28px 18px;
  text-align: center;
  background: #f8fafc;
  border-radius: 16px;
  color: #94a3b8;
  font-size: 13.5px;
}
.trend-canvas {
  position: relative;
}
.trend-svg {
  width: 100%;
  height: auto;
  display: block;
  overflow: visible;
}
.ref-line {
  stroke: #f1f5f9;
  stroke-width: 1;
}
.ref-line.highlight {
  stroke: #dbeafe;
  stroke-dasharray: 4 4;
}
.axis-num {
  font-size: 11px;
  fill: #94a3b8;
}
.trend-line {
  fill: none;
  stroke: #2563eb;
  stroke-width: 2.8;
  stroke-linecap: round;
}
.node-group {
  cursor: pointer;
}
.node-dot {
  fill: #ffffff;
  stroke: #2563eb;
  stroke-width: 2.6;
  transition: all 0.2s ease;
}
.node-dot.selected {
  fill: #2563eb;
  stroke: #dbeafe;
  stroke-width: 4;
}
.node-score {
  font-size: 11.5px;
  font-weight: 700;
  fill: #1e40af;
}
.node-date {
  font-size: 11px;
  fill: #64748b;
}
.floating-pill-tip {
  margin-top: 8px;
  padding: 6px 14px;
  border-radius: 999px;
  background: #eff6ff;
  color: #1e3a8a;
  font-size: 12px;
  display: inline-flex;
  align-items: center;
  gap: 10px;
}
</style>
