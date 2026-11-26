import { createApp } from 'vue'
import './style.css'
import App from './App.vue'
import router from './router'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'

// 发版后旧标签页异步分包哈希失效自愈（10秒防死循环保护）
window.addEventListener('vite:preloadError', (event) => {
  event.preventDefault()
  const key = 'offerpilot_chunk_reload_at'
  const last = Number(sessionStorage.getItem(key) || '0')
  if (Date.now() - last > 10000) {
    sessionStorage.setItem(key, String(Date.now()))
    window.location.reload()
  }
})

const app = createApp(App)
app.use(router)
app.use(ElementPlus)
app.mount('#app')
