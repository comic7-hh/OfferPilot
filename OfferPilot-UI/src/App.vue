<script setup lang="ts">
</script>

<template>
  <router-view></router-view>
</template>

<style>
:root {
  /* Apple iOS 17/18 Human Interface Guidelines System Palette */
  --ios-blue: #007aff;
  --ios-blue-hover: #0071eb;
  --ios-blue-active: #0062cc;
  --ios-green: #34c759;
  --ios-indigo: #5856d6;
  --ios-orange: #ff9500;
  --ios-red: #ff3b30;
  --ios-teal: #30b0c7;
  --ios-gray: #8e8e93;

  /* iOS Backgrounds, Vibrancy & Fills */
  --ios-bg-grouped: #f2f2f7;
  --ios-bg-elevated: #ffffff;
  --ios-glass-bg: rgba(255, 255, 255, 0.78);
  --ios-glass-bg-heavy: rgba(255, 255, 255, 0.9);
  --ios-glass-border: rgba(255, 255, 255, 0.72);
  --ios-hairline: rgba(60, 60, 67, 0.11);
  --ios-fill-tertiary: rgba(118, 118, 128, 0.12);
  --ios-fill-quaternary: rgba(116, 116, 128, 0.08);
  --ios-blur: saturate(180%) blur(24px);

  /* iOS Typography Colors */
  --ios-label-primary: #1c1c1e;
  --ios-label-secondary: rgba(60, 60, 67, 0.68);
  --ios-label-tertiary: rgba(60, 60, 67, 0.42);

  /* Apple Spring Physics Curves */
  --ios-spring: cubic-bezier(0.22, 1, 0.36, 1);
  --ios-spring-bouncy: cubic-bezier(0.34, 1.56, 0.64, 1);
  --ios-spring-sheet: cubic-bezier(0.32, 0.72, 0, 1);

  /* iOS Multi-layer Ambient Shadows */
  --ios-shadow-xs: 0 1px 3px rgba(0, 0, 0, 0.04), 0 0.5px 1px rgba(0, 0, 0, 0.03);
  --ios-shadow-card: 0 8px 26px rgba(0, 0, 0, 0.045), 0 1px 3px rgba(0, 0, 0, 0.03);
  --ios-shadow-hover: 0 14px 36px rgba(0, 0, 0, 0.075), 0 2px 6px rgba(0, 0, 0, 0.04);
  --ios-shadow-sheet: 0 28px 68px rgba(0, 0, 0, 0.16), 0 4px 14px rgba(0, 0, 0, 0.06);

  /* Element Plus System Token Mapping */
  --el-color-primary: #007aff;
  --el-color-primary-light-3: #4da2ff;
  --el-color-primary-light-5: #80bdff;
  --el-color-primary-light-7: #b3d7ff;
  --el-color-primary-light-8: #cce4ff;
  --el-color-primary-light-9: #eaf4ff;
  --el-color-primary-dark-2: #0062cc;
  --el-color-success: #34c759;
  --el-color-warning: #ff9500;
  --el-color-danger: #ff3b30;
  --el-color-error: #ff3b30;
  --el-color-info: #8e8e93;
  --el-border-radius-base: 14px;
  --el-border-radius-small: 10px;
  --el-border-radius-round: 9999px;
}

html, body, #app {
  margin: 0;
  padding: 0;
  height: 100%;
  color: var(--ios-label-primary);
  background-color: var(--ios-bg-grouped);
  font-family: -apple-system, BlinkMacSystemFont, "SF Pro Text", "SF Pro Display", "PingFang SC", "HarmonyOS Sans SC", "Helvetica Neue", "Microsoft YaHei UI", sans-serif;
  letter-spacing: -0.012em;
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}
</style>
