<script setup lang="ts">
import { ref, reactive } from 'vue';
import { ElMessage } from 'element-plus';
import type { FormInstance, FormRules } from 'element-plus';
import request from '../utils/request';
import { useRouter } from 'vue-router';
import { Monitor, Document, Aim } from '@element-plus/icons-vue';
import BrandLogo from '../components/BrandLogo.vue';

const router = useRouter();
const isLogin = ref(true);
const loading = ref(false);

const loginFormRef = ref<FormInstance>();
const registerFormRef = ref<FormInstance>();

const loginForm = reactive({
  account: '',
  password: '',
  remember: false
});

const registerForm = reactive({
  account: '',
  username: '',
  password: '',
  confirmPassword: '',
  captchaCode: '',
  uuid: ''
});

// 自定义正则与强校验规则
const validateAccount = (_rule: any, value: string, callback: any) => {
  const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
  const phoneRegex = /^1[3-9]\d{9}$/;
  if (value === '') {
    callback(new Error('请输入邮箱或手机号'));
  } else if (!emailRegex.test(value) && !phoneRegex.test(value)) {
    callback(new Error('请输入正确的邮箱或11位手机号'));
  } else {
    callback();
  }
};

const validatePass2 = (_rule: any, value: string, callback: any) => {
  if (value === '') {
    callback(new Error('请再次输入密码以确认'));
  } else if (value !== registerForm.password) {
    callback(new Error('两次输入的密码不一致'));
  } else {
    callback();
  }
};

const loginRules = reactive<FormRules>({
  account: [{ required: true, message: '请输入用户名、邮箱或手机号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
});

const registerRules = reactive<FormRules>({
  account: [{ required: true, validator: validateAccount, trigger: 'blur' }],
  username: [
    { required: true, message: '请设置一个用户名', trigger: 'blur' },
    // 异步拦截首尾空格
    { 
      validator: (_rule: any, value: string, callback: any) => {
        if (value.trim() === '') callback(new Error('用户名不能全为空格'));
        else callback();
      },
      trigger: 'blur' 
    }
  ],
  password: [
    { required: true, message: '请设置密码', trigger: 'blur' },
    { min: 6, message: '为了你的账户安全，密码不能少于 6 位', trigger: 'blur' }
  ],
  confirmPassword: [{ required: true, validator: validatePass2, trigger: 'blur' }],
  captchaCode: [{ required: true, message: '请输入右侧的图形验证码', trigger: 'blur' }]
});

// 验证码图片
const captchaUrl = ref('');

const refreshCaptcha = async () => {
  try {
    const res: any = await request.get('/api/auth/captcha');
    captchaUrl.value = res.base64Img;
    registerForm.uuid = res.uuid;
  } catch (error) {
    console.error('获取验证码失败', error);
  }
};

const toggleMode = () => {
  isLogin.value = !isLogin.value;
  // 切换到注册页面时刷新一次验证码，且清空表单
  if (!isLogin.value) {
    registerFormRef.value?.resetFields();
    refreshCaptcha();
  } else {
    loginFormRef.value?.resetFields();
  }
};

const handleLogin = async () => {
  if (!loginFormRef.value) return;
  await loginFormRef.value.validate(async (valid) => {
    if (valid) {
      loading.value = true;
      try {
        const res: any = await request.post('/api/auth/login', {
          account: loginForm.account.trim(),
          password: loginForm.password
        });
        // 按标签页隔离登录会话，允许同浏览器不同标签页同时登录管理员与求职者账号
        sessionStorage.setItem('accessToken', res.accessToken);
        sessionStorage.setItem('refreshToken', res.refreshToken);
        sessionStorage.setItem('userRole', res.role || 'USER');
        sessionStorage.setItem('userEmail', res.email || loginForm.account.trim());
        localStorage.removeItem('accessToken');
        localStorage.removeItem('refreshToken');
        localStorage.removeItem('userRole');
        localStorage.removeItem('userEmail');
        ElMessage.success('欢迎回来！');
        
        // 角色分流：管理员直接进入监控管理台，普通求职者进入个人工作台
        if (res.role === 'ADMIN') {
          router.push('/admin/overview');
        } else {
          router.push('/dashboard');
        }
      } catch (error) {
      } finally {
        loading.value = false;
      }
    }
  });
};

const handleRegister = async () => {
  if (!registerFormRef.value) return;
  await registerFormRef.value.validate(async (valid) => {
    if (valid) {
      loading.value = true;
      try {
        await request.post('/api/auth/register', {
          account: registerForm.account.trim(),
          username: registerForm.username.trim(), // 提交前二次去重
          password: registerForm.password,
          captchaCode: registerForm.captchaCode,
          uuid: registerForm.uuid
        });
        ElMessage.success('账号创建成功，快登录试试吧');
        toggleMode();
      } catch (error) {
        refreshCaptcha();
        registerForm.captchaCode = '';
      } finally {
        loading.value = false;
      }
    }
  });
};
</script>

<template>
  <div class="page-container">
    <div class="main-card">
      
      <!-- 左侧品牌与特性区 -->
      <div class="brand-side">
        <div class="brand-bg-pattern"></div>
        <div class="brand-content">
          <div class="brand-header">
            <BrandLogo size="lg" />
          </div>
          <p class="slogan">找到更适合你的岗位，准备更有底气的面试</p>
          
          <div class="feature-list">
            <div class="feature-card">
              <div class="feature-icon"><el-icon><Aim /></el-icon></div>
              <div class="feature-text">
                <h3>岗位匹配</h3>
                <p>分析职位要求与个人技能差距</p>
              </div>
            </div>
            <div class="feature-card">
              <div class="feature-icon"><el-icon><Document /></el-icon></div>
              <div class="feature-text">
                <h3>简历优化</h3>
                <p>生成具有针对性的可确认修改建议</p>
              </div>
            </div>
            <div class="feature-card">
              <div class="feature-icon"><el-icon><Monitor /></el-icon></div>
              <div class="feature-text">
                <h3>模拟面试</h3>
                <p>围绕目标岗位进行真实的问答训练</p>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 右侧表单区 -->
      <div class="form-side">
        <div class="form-header">
          <transition name="fade-up" mode="out-in">
            <div v-if="isLogin" key="title-login">
              <h2 class="card-title">欢迎回来</h2>
              <p class="card-subtitle">继续你的求职规划之旅</p>
            </div>
            <div v-else key="title-register">
              <h2 class="card-title">创建账号</h2>
              <p class="card-subtitle">开始规划你的求职路径</p>
            </div>
          </transition>
        </div>

        <div class="form-body">
          <transition name="slide-fade" mode="out-in">
            
            <!-- 登录视图 (替换为 el-form) -->
            <el-form
              v-if="isLogin" key="form-login"
              ref="loginFormRef"
              :model="loginForm"
              :rules="loginRules"
              class="form-wrapper"
              label-position="top"
              hide-required-asterisk
            >
              <el-form-item label="账号" prop="account">
                <el-input v-model="loginForm.account" placeholder="用户名 / 邮箱 / 手机号" class="ios-input" @keyup.enter="handleLogin"/>
              </el-form-item>
              <el-form-item label="密码" prop="password">
                <el-input v-model="loginForm.password" type="password" show-password placeholder="请输入密码" class="ios-input" @keyup.enter="handleLogin"/>
              </el-form-item>
              
              <div class="options">
                <el-checkbox v-model="loginForm.remember">记住我</el-checkbox>
                <a href="#" class="forgot-link">忘记密码？</a>
              </div>
              <el-button type="primary" class="submit-btn" :loading="loading" @click="handleLogin">
                登 录
                <el-icon class="btn-icon"><Right /></el-icon>
              </el-button>
              <div class="switch-mode">
                还没有账号？ <a href="#" @click.prevent="toggleMode">立即注册</a>
              </div>
            </el-form>

            <!-- 注册视图 (替换为 el-form) -->
            <el-form
              v-else key="form-register"
              ref="registerFormRef"
              :model="registerForm"
              :rules="registerRules"
              class="form-wrapper"
              label-position="top"
              hide-required-asterisk
            >
              <el-form-item label="联系方式" prop="account">
                <el-input v-model="registerForm.account" placeholder="输入邮箱或手机号注册" class="ios-input" />
              </el-form-item>
              
              <el-form-item label="用户名" prop="username">
                <el-input v-model="registerForm.username" placeholder="请设置登录用户名" class="ios-input" />
              </el-form-item>

              <!-- 密码双栏 -->
              <el-row :gutter="12">
                <el-col :span="12">
                  <el-form-item label="密码" prop="password">
                    <el-input v-model="registerForm.password" type="password" show-password placeholder="设置密码" class="ios-input" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="确认密码" prop="confirmPassword">
                    <el-input v-model="registerForm.confirmPassword" type="password" show-password placeholder="再输一次" class="ios-input" />
                  </el-form-item>
                </el-col>
              </el-row>

              <el-form-item label="安全验证" prop="captchaCode">
                <div class="captcha-row">
                  <el-input v-model="registerForm.captchaCode" placeholder="输入图形验证码" class="ios-input captcha-input" @keyup.enter="handleRegister"/>
                  <img v-if="captchaUrl" :src="captchaUrl" class="captcha-img" @click="refreshCaptcha" alt="点击刷新" title="点击刷新" />
                </div>
              </el-form-item>

              <el-button type="primary" class="submit-btn register-btn" :loading="loading" @click="handleRegister">
                注 册
                <el-icon class="btn-icon"><Right /></el-icon>
              </el-button>
              <div class="switch-mode">
                已有账号？ <a href="#" @click.prevent="toggleMode">去登录</a>
              </div>
            </el-form>

          </transition>
        </div>
      </div>
    </div>
    
    <!-- 全局绝对居中底部声明，剥离出白底卡片 -->
    <div class="global-trust-note">
      注册即表示你同意服务条款与隐私政策。你的简历仅用于个性化分析。
    </div>
  </div>
</template>

<style scoped>
.page-container {
  display: flex;
  flex-direction: column;
  height: 100vh;
  min-height: 720px;
  overflow: auto; /* 在极小屏幕下提供滚动能力，防止内容截断 */
  background: linear-gradient(135deg, #f0f4f8 0%, #d9e2ec 100%);
  align-items: center;
  justify-content: center;
}

.main-card {
  width: 1040px; 
  height: 600px; /* 适当压缩整体高度适配屏幕 */
  background: #fff;
  border-radius: 24px;
  box-shadow: 0 20px 40px rgba(0, 0, 0, 0.08), 0 1px 3px rgba(0,0,0,0.05);
  display: flex;
  overflow: hidden;
  flex-shrink: 0;
  margin-top: auto; /* 将自身与底部的声明对齐到适中位置 */
  margin-bottom: 30px;
}

.brand-side {
  flex: 0 0 50%;
  background: linear-gradient(135deg, #e6f0fa 0%, #eff4f9 100%);
  display: flex;
  align-items: flex-start; /* 顶部对齐 */
  justify-content: center;
  position: relative;
  border-right: 1px solid rgba(255, 255, 255, 0.5);
  padding-top: 60px; /* 统一的顶部留白标尺 */
}

.brand-bg-pattern {
  position: absolute;
  top: 0; left: 0; right: 0; bottom: 0;
  background: radial-gradient(circle at 0% 0%, rgba(59, 130, 246, 0.05) 0%, transparent 60%);
  pointer-events: none;
}

.brand-content {
  position: relative;
  z-index: 1;
  max-width: 400px;
  width: 100%;
}

.brand-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.logo-icon {
  width: 42px;
  height: 42px;
  background: #3b82f6;
  color: #fff;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  box-shadow: 0 4px 12px rgba(59, 130, 246, 0.3);
}

.logo-title {
  font-size: 28px;
  font-weight: 700;
  margin: 0;
  color: #1e293b;
  letter-spacing: -0.5px;
}

.slogan {
  font-size: 16px;
  color: #64748b;
  margin-bottom: 40px;
  line-height: 1.5;
}

.feature-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.feature-card {
  background: rgba(255, 255, 255, 0.6);
  border: 1px solid rgba(255, 255, 255, 0.8);
  padding: 16px 20px;
  border-radius: 16px;
  display: flex;
  align-items: center;
  gap: 16px;
  backdrop-filter: blur(10px);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.02);
  transition: all 0.3s cubic-bezier(0.25, 0.8, 0.25, 1);
}

.feature-card:hover {
  transform: translateY(-3px);
  box-shadow: 0 8px 24px rgba(59, 130, 246, 0.08);
  background: rgba(255, 255, 255, 0.9);
}

.feature-icon {
  width: 42px;
  height: 42px;
  border-radius: 12px;
  background: #eef2f6;
  color: #3b82f6;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  flex-shrink: 0;
  transition: all 0.3s ease;
}

.feature-card:hover .feature-icon {
  background: #3b82f6;
  color: #fff;
}

.feature-text {
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.feature-text h3 {
  margin: 0 0 4px 0;
  font-size: 16px;
  font-weight: 600;
  color: #334155;
}

.feature-text p {
  margin: 0;
  font-size: 13px;
  color: #64748b;
  line-height: 1.4;
}

.form-side {
  flex: 0 0 50%;
  background-color: #ffffff;
  padding: 60px 50px 30px; /* 强制顶部留白 60px 锁齐左侧 */
  display: flex;
  flex-direction: column;
  justify-content: flex-start; /* 顶部对齐 */
}

.form-header {
  margin-bottom: 24px;
  height: 60px;
}

.card-title {
  font-size: 26px;
  color: #0f172a;
  margin: 0 0 6px 0;
  font-weight: 700;
}

.card-subtitle {
  margin: 0;
  font-size: 14px;
  color: #64748b;
}

.form-body {
  position: relative;
  min-height: 380px; 
}

.form-wrapper {
  width: 100%;
}

/* 覆盖 el-form-item 的底层样式，保持间距舒适度 */
:deep(.el-form-item) {
  margin-bottom: 18px;
}

:deep(.el-form-item__label) {
  padding-bottom: 4px;
  line-height: 1.2;
  font-size: 13px;
  font-weight: 500;
  color: #475569;
}

:deep(.ios-input .el-input__wrapper) {
  height: 48px;
  border-radius: 12px;
  background-color: #f8fafc;
  box-shadow: inset 0 0 0 1px #e2e8f0 !important;
  transition: all 0.3s cubic-bezier(0.25, 0.8, 0.25, 1);
}

:deep(.ios-input .el-input__wrapper.is-focus) {
  background-color: #fff;
  box-shadow: inset 0 0 0 1px #3b82f6, 0 0 0 3px rgba(59, 130, 246, 0.1) !important;
}

:deep(.ios-input .el-input__inner) {
  font-size: 15px;
  color: #1e293b;
}

:deep(.el-form-item__error) {
  padding-top: 4px;
  font-size: 12px;
}

.captcha-row {
  display: flex;
  gap: 12px;
  align-items: center;
  width: 100%;
}

.captcha-input {
  flex: 1;
}

.captcha-img {
  width: 120px;
  height: 48px;
  border-radius: 12px;
  cursor: pointer;
  border: 1px solid #e2e8f0;
  transition: opacity 0.2s;
  object-fit: cover;
}

.captcha-img:hover {
  opacity: 0.8;
}

.options {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24px;
}

.forgot-link {
  font-size: 14px;
  color: #3b82f6;
  text-decoration: none;
  font-weight: 500;
}

.forgot-link:hover {
  color: #2563eb;
}

.submit-btn {
  width: 100%;
  height: 48px;
  font-size: 16px;
  font-weight: 600;
  border-radius: 12px;
  background-color: #1e293b;
  border: none;
  transition: all 0.3s;
  margin-top: 4px;
}

.submit-btn:hover {
  background-color: #0f172a;
  transform: translateY(-2px);
  box-shadow: 0 6px 16px rgba(15, 23, 42, 0.15);
}

.register-btn {
  background-color: #3b82f6; 
}

.register-btn:hover {
  background-color: #2563eb;
  box-shadow: 0 6px 16px rgba(37, 99, 235, 0.2);
}

.btn-icon {
  margin-left: 6px;
  transition: transform 0.3s;
}

.submit-btn:hover .btn-icon {
  transform: translateX(4px);
}

.switch-mode {
  margin-top: 20px;
  text-align: center;
  font-size: 14px;
  color: #64748b;
}

.switch-mode a {
  color: #3b82f6;
  text-decoration: none;
  font-weight: 600;
  padding: 4px 8px;
  border-radius: 6px;
}

.switch-mode a:hover {
  background: rgba(59, 130, 246, 0.05);
  color: #2563eb;
}

/* 全局剥离的底部声明区 */
.global-trust-note {
  font-size: 13px;
  color: #94a3b8;
  text-align: center;
  line-height: 1.6;
  padding-bottom: 24px;
  flex-shrink: 0;
}

.slide-fade-enter-active {
  transition: all 0.4s cubic-bezier(0.25, 0.8, 0.25, 1);
}
.slide-fade-leave-active {
  transition: all 0.2s ease;
}
.slide-fade-enter-from {
  transform: translateX(20px);
  opacity: 0;
}
.slide-fade-leave-to {
  transform: translateX(-20px);
  opacity: 0;
}

.fade-up-enter-active, .fade-up-leave-active {
  transition: all 0.3s ease;
}
.fade-up-enter-from { opacity: 0; transform: translateY(10px); }
.fade-up-leave-to { opacity: 0; transform: translateY(-10px); }
</style>
