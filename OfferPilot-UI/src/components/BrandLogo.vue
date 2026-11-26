<script setup lang="ts">
import { useId } from 'vue';

withDefaults(defineProps<{
  size?: 'md' | 'lg';
  clickable?: boolean;
}>(), {
  size: 'md',
  clickable: false
});

const uid = useId();
const bgId = `op-bg-${uid}`;
const shadeId = `op-shade-${uid}`;
const arcId = `op-arc-${uid}`;
</script>

<template>
  <div class="brand-logo" :class="[`size-${size}`, { 'is-clickable': clickable }]">
    <svg class="brand-emblem" viewBox="0 0 64 64" fill="none" aria-hidden="true">
      <defs>
        <linearGradient :id="bgId" x1="6" y1="58" x2="58" y2="6" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stop-color="#1E3A8A" />
          <stop offset="52%" stop-color="#2563EB" />
          <stop offset="100%" stop-color="#06B6D4" />
        </linearGradient>
        <linearGradient :id="shadeId" x1="22" y1="44" x2="44" y2="20" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stop-color="#93C5FD" />
          <stop offset="100%" stop-color="#DBEAFE" />
        </linearGradient>
      </defs>
      <rect x="3" y="3" width="58" height="58" rx="16" :fill="`url(#${bgId})`" />
      <rect x="4" y="4" width="56" height="56" rx="15" stroke="#FFFFFF" stroke-opacity="0.24" stroke-width="1.5" />
      <path d="M13 48C20 46 28 40 35 31" stroke="#BAE6FD" stroke-opacity="0.6" stroke-width="2.4" stroke-linecap="round" />
      <g class="plane-group">
        <path d="M27.5 35.5L48.5 15.5L32.5 47.5L27.5 35.5Z" :fill="`url(#${shadeId})`" />
        <path d="M13.5 29.5L48.5 15.5L27.5 35.5L13.5 29.5Z" fill="#FFFFFF" />
        <path d="M27.5 35.5L25.5 45.5L31.2 40.2" fill="#60A5FA" />
      </g>
      <path d="M50 10L51.3 13.7L55 15L51.3 16.3L50 20L48.7 16.3L45 15L48.7 13.7L50 10Z" fill="#FDE047" />
    </svg>

    <div class="wordmark-wrap" aria-label="OfferPilot">
      <span class="word-offer">Offer</span><span class="word-pilot">Pilot</span>
      <svg class="pilot-arc" viewBox="0 0 120 12" fill="none" aria-hidden="true">
        <defs>
          <linearGradient :id="arcId" x1="0" y1="6" x2="120" y2="2" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stop-color="#2563EB" stop-opacity="0" />
            <stop offset="35%" stop-color="#2563EB" stop-opacity="0.75" />
            <stop offset="100%" stop-color="#06B6D4" stop-opacity="0.95" />
          </linearGradient>
        </defs>
        <path d="M4 9.5C38 10.5 78 6.8 117 2" :stroke="`url(#${arcId})`" stroke-width="2.2" stroke-linecap="round" />
      </svg>
    </div>
  </div>
</template>

<style scoped>
.brand-logo {
  display: inline-flex;
  align-items: center;
  gap: 11px;
  user-select: none;
}

.brand-logo.is-clickable {
  cursor: pointer;
}

.brand-emblem {
  width: 34px;
  height: 34px;
  flex-shrink: 0;
  filter: drop-shadow(0 4px 10px rgba(37, 99, 235, 0.22));
  transition: transform 0.28s cubic-bezier(0.34, 1.56, 0.64, 1);
}

.plane-group {
  transition: transform 0.28s cubic-bezier(0.34, 1.56, 0.64, 1);
  transform-origin: center;
}

.brand-logo.is-clickable:hover .brand-emblem {
  transform: translateY(-1px) scale(1.04);
}

.brand-logo.is-clickable:hover .plane-group {
  transform: translate(1.5px, -1.5px);
}

.wordmark-wrap {
  position: relative;
  display: inline-flex;
  align-items: baseline;
  line-height: 1;
  padding-bottom: 3px;
}

/* 典雅衬线雕塑感 Offer + 灵动流线斜体艺术字 Pilot */
.word-offer {
  font-family: 'Georgia', 'Playfair Display', 'Book Antiqua', 'Times New Roman', serif;
  font-weight: 800;
  font-style: italic;
  letter-spacing: -0.03em;
  color: #0f172a;
}

.word-pilot {
  font-family: 'Trebuchet MS', 'Optima', 'Segoe UI', system-ui, sans-serif;
  font-weight: 900;
  font-style: italic;
  letter-spacing: -0.02em;
  margin-left: 1px;
  padding-right: 3px;
  background: linear-gradient(120deg, #1d4ed8 0%, #2563eb 48%, #06b6d4 100%);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.pilot-arc {
  position: absolute;
  right: 0;
  bottom: -2px;
  width: 66%;
  height: 7px;
  pointer-events: none;
}

.size-md .word-offer,
.size-md .word-pilot {
  font-size: 23px;
}

.size-lg {
  gap: 13px;
}

.size-lg .brand-emblem {
  width: 44px;
  height: 44px;
}

.size-lg .word-offer,
.size-lg .word-pilot {
  font-size: 31px;
}

.size-lg .pilot-arc {
  height: 9px;
  bottom: -3px;
}
</style>
