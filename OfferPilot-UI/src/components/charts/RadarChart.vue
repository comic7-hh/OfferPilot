<script setup lang="ts">
import { computed, ref } from 'vue';

export interface RadarDimension {
  name: string;
  score: number;
}

const props = defineProps<{
  items: RadarDimension[];
  averageScore?: number;
}>();

const hoveredIdx = ref<number | null>(null);

// 保证至少 4 个对称维度，使多边形蛛网始终舒展美观
const normalizedDims = computed<RadarDimension[]>(() => {
  const raw = (props.items || []).slice(0, 6).map(d => ({
    name: d.name.length > 7 ? d.name.slice(0, 7) + '…' : d.name,
    score: Math.max(0, Math.min(100, Math.round(d.score || 0)))
  }));
  const fallbackScore = props.averageScore ?? (raw[0]?.score ?? 75);
  const presets = ['技术深度', '项目实战', '场景分析', '逻辑表达'];
  let idx = 0;
  while (raw.length < 4 && idx < presets.length) {
    const candidate = presets[idx++]!;
    if (!raw.some(r => r.name.includes(candidate.slice(0, 2)))) {
      raw.push({ name: candidate, score: fallbackScore });
    }
  }
  return raw;
});

const size = 280;
const cx = size / 2;
const cy = size / 2;
const radius = 88;
const levels = [0.25, 0.5, 0.75, 1];

function polarPoint(index: number, total: number, ratio: number) {
  const angle = -Math.PI / 2 + (index * 2 * Math.PI) / total;
  return {
    x: Number((cx + radius * ratio * Math.cos(angle)).toFixed(2)),
    y: Number((cy + radius * ratio * Math.sin(angle)).toFixed(2))
  };
}

const gridPolygons = computed(() => {
  const total = normalizedDims.value.length;
  return levels.map(level =>
    normalizedDims.value
      .map((_, i) => {
        const p = polarPoint(i, total, level);
        return `${p.x},${p.y}`;
      })
      .join(' ')
  );
});

const axes = computed(() => {
  const total = normalizedDims.value.length;
  return normalizedDims.value.map((dim, i) => {
    const end = polarPoint(i, total, 1);
    const labelPos = polarPoint(i, total, 1.27);
    const valPos = polarPoint(i, total, Math.max(0.12, dim.score / 100));
    return {
      ...dim,
      end,
      labelPos,
      valPos
    };
  });
});

const valuePolygon = computed(() =>
  axes.value.map(a => `${a.valPos.x},${a.valPos.y}`).join(' ')
);
</script>

<template>
  <div class="ios-radar-wrap">
    <svg :viewBox="`0 0 ${size} ${size}`" class="radar-svg" role="img" aria-label="考察维度能力雷达图">
      <defs>
        <linearGradient id="offerpilotRadarFill" x1="0%" y1="0%" x2="100%" y2="100%">
          <stop offset="0%" stop-color="#3b82f6" stop-opacity="0.34" />
          <stop offset="100%" stop-color="#6366f1" stop-opacity="0.16" />
        </linearGradient>
      </defs>

      <!-- 同心蛛网层 -->
      <polygon
        v-for="(pts, idx) in gridPolygons"
        :key="'g' + idx"
        :points="pts"
        class="grid-poly"
      />

      <!-- 辐射轴线 -->
      <line
        v-for="(axis, idx) in axes"
        :key="'a' + idx"
        :x1="cx"
        :y1="cy"
        :x2="axis.end.x"
        :y2="axis.end.y"
        class="axis-line"
      />

      <!-- 能力得分多边形 -->
      <polygon :points="valuePolygon" fill="url(#offerpilotRadarFill)" class="value-poly" />

      <!-- 顶点圆珠 -->
      <g v-for="(axis, idx) in axes" :key="'p' + idx">
        <circle
          :cx="axis.valPos.x"
          :cy="axis.valPos.y"
          :r="hoveredIdx === idx ? 6 : 4.2"
          class="value-dot"
          @mouseenter="hoveredIdx = idx"
          @mouseleave="hoveredIdx = null"
        />
        <text
          :x="axis.labelPos.x"
          :y="axis.labelPos.y - 5"
          text-anchor="middle"
          dominant-baseline="middle"
          class="dim-label"
        >
          {{ axis.name }}
        </text>
        <text
          :x="axis.labelPos.x"
          :y="axis.labelPos.y + 11"
          text-anchor="middle"
          dominant-baseline="middle"
          class="dim-score"
        >
          {{ axis.score }}分
        </text>
      </g>
    </svg>
  </div>
</template>

<style scoped>
.ios-radar-wrap {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
}
.radar-svg {
  width: 100%;
  max-width: 280px;
  height: auto;
  overflow: visible;
}
.grid-poly {
  fill: none;
  stroke: #e2e8f0;
  stroke-width: 1.1;
}
.axis-line {
  stroke: #e2e8f0;
  stroke-width: 1;
  stroke-dasharray: 3 3;
}
.value-poly {
  stroke: #2563eb;
  stroke-width: 2.4;
  stroke-linejoin: round;
  transition: all 0.35s ease;
}
.value-dot {
  fill: #ffffff;
  stroke: #2563eb;
  stroke-width: 2.5;
  cursor: pointer;
  transition: r 0.2s ease;
}
.dim-label {
  font-size: 11.5px;
  font-weight: 600;
  fill: #334155;
}
.dim-score {
  font-size: 11px;
  font-weight: 700;
  fill: #2563eb;
}
</style>
