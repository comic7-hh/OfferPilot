<script setup lang="ts">
import { ref, reactive } from 'vue';
import { ElMessage } from 'element-plus';
import type { FormInstance, FormRules } from 'element-plus';
import request from '../utils/request';
import { useRouter } from 'vue-router';
import { Monitor, Document, Aim, Right } from '@element-plus/icons-vue';
import BrandLogo from '../components/BrandLogo.vue';

const router = useRouter();
const isLogin = ref(true);
const loading = ref(false);
const shakeForm = ref(false);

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

const triggerIosShake = () => {
  shakeForm.value = false;
  requestAnimationFrame(() => {
    shakeForm.value = true;
    setTimeout(() => {
      shakeForm.value = false;
    }, 440);
  });
};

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
    if (!valid) {
      triggerIosShake();
      return;
    }
    loading.value = true;
    try {
      const res: any = await request.post('/api/auth/login', {
        account: loginForm.account.trim(),
        password: loginForm.password
      });
      localStorage.setItem('accessToken', res.accessToken);
      localStorage.setItem('refreshToken', res.refreshToken);
      localStorage.setItem('userRole', res.role || 'USER');
      localStorage.setItem('userEmail', res.email || loginForm.account.trim());
      ElMessage.success('欢迎回来！');

      if (res.role === 'ADMIN') {
        router.push('/admin/overview');
      } else {
        router.push('/dashboard');
      }
    } catch {
      triggerIosShake();
    } finally {
      loading.value = false;
    }
  });
};

const handleRegister = async () => {
  if (!registerFormRef.value) return;
  await registerFormRef.value.validate(async (valid) => {
    if (!valid) {
      triggerIosShake();
      return;
    }
    loading.value = true;
    try {
      await request.post('/api/auth/register', {
        account: registerForm.account.trim(),
        username: registerForm.username.trim(),
        password: registerForm.password,
        captchaCode: registerForm.captchaCode,
        uuid: registerForm.uuid
      });
      ElMessage.success('账号创建成功，快登录试试吧');
      toggleMode();
    } catch {
      triggerIosShake();
      refreshCaptcha();
      registerForm.captchaCode = '';
    } finally {
      loading.value = false;
    }
  });
};
</script>

<template>
  <div class="page-container">
    <!-- Apple iCloud 流体光晕氛围背景 -->
    <div class="ambient-orb orb-1"></div>
    <div class="ambient-orb orb-2"></div>
    <div class="ambient-orb orb-3"></div>

    <div class="main-card" :class="{ 'ios-shake': shakeForm }">
      <!-- 左侧品牌与特性区 -->
      <div class="brand-side">
        <div class="brand-content">
          <div class="brand-header">
            <BrandLogo size="lg" />
          </div>
          <p class="slogan">找到更契合你的岗位，从容应对每一场技术对答</p>

          <div class="feature-list">
            <div class="feature-card">
              <div class="feature-icon icon-blue"><el-icon><Aim /></el-icon></div>
              <div class="feature-text">
                <h3>智能岗位匹配</h3>
                <p>实时对标 JD 技能缺口，定制防幻觉专属简历</p>
              </div>
            </div>
            <div class="feature-card">
              <div class="feature-icon icon-indigo"><el-icon><Document /></el-icon></div>
              <div class="feature-text">
                <h3>高保真多套简历</h3>
                <p>全维度解析证件照与经历，一键切换大厂 A4 模板</p>
              </div>
            </div>
            <div class="feature-card">
              <div class="feature-icon icon-green"><el-icon><Monitor /></el-icon></div>
              <div class="feature-text">
                <h3>对话式模拟面试</h3>
                <p>自适应深挖追问、破题提示与错题本闭环沉淀</p>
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
              <h2 class="card-title">登录 OfferPilot</h2>
              <p class="card-subtitle">使用你的账号继续智能求职之旅</p>
            </div>
            <div v-else key="title-register">
              <h2 class="card-title">创建新账号</h2>
              <p class="card-subtitle">一分钟开启一站式求职领航空间</p>
            </div>
          </transition>
        </div>

        <div class="form-body">
          <transition name="slide-fade" mode="out-in">
            <!-- 登录视图 -->
            <el-form
              v-if="isLogin"
              key="form-login"
              ref="loginFormRef"
              :model="loginForm"
              :rules="loginRules"
              class="form-wrapper"
              label-position="top"
              hide-required-asterisk
            >
              <el-form-item label="账号" prop="account">
                <el-input
                  v-model="loginForm.account"
                  placeholder="用户名 / 邮箱 / 手机号"
                  class="ios-input"
                  @keyup.enter="handleLogin"
                />
              </el-form-item>
              <el-form-item label="密码" prop="password">
                <el-input
                  v-model="loginForm.password"
                  type="password"
                  show-password
                  placeholder="请输入登录密码"
                  class="ios-input"
                  @keyup.enter="handleLogin"
                />
              </el-form-item>

              <div class="options">
                <el-checkbox v-model="loginForm.remember">保持登录</el-checkbox>
                <a href="#" class="forgot-link" @click.prevent="ElMessage.info('如需重置密码请联系管理员或在安全控制台操作')">
                  忘记密码？
                </a>
              </div>
              <el-button type="primary" class="submit-btn" :loading="loading" @click="handleLogin">
                登 录
                <el-icon class="btn-icon"><Right /></el-icon>
              </el-button>
              <div class="switch-mode">
                还没有账号？ <a href="#" @click.prevent="toggleMode">立即创建 →</a>
              </div>
            </el-form>

            <!-- 注册视图 -->
            <el-form
              v-else
              key="form-register"
              ref="registerFormRef"
              :model="registerForm"
              :rules="registerRules"
              class="form-wrapper"
              label-position="top"
              hide-required-asterisk
            >
              <el-form-item label="联系方式" prop="account">
                <el-input v-model="registerForm.account" placeholder="输入邮箱或 11 位手机号" class="ios-input" />
              </el-form-item>

              <el-form-item label="用户名" prop="username">
                <el-input v-model="registerForm.username" placeholder="设置你的昵称或登录名" class="ios-input" />
              </el-form-item>

              <el-row :gutter="12">
                <el-col :span="12">
                  <el-form-item label="密码" prop="password">
                    <el-input
                      v-model="registerForm.password"
                      type="password"
                      show-password
                      placeholder="不少于 6 位"
                      class="ios-input"
                    />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="确认密码" prop="confirmPassword">
                    <el-input
                      v-model="registerForm.confirmPassword"
                      type="password"
                      show-password
                      placeholder="再次输入确认"
                      class="ios-input"
                    />
                  </el-form-item>
                </el-col>
              </el-row>

              <el-form-item label="安全图形验证" prop="captchaCode">
                <div class="captcha-row">
                  <el-input
                    v-model="registerForm.captchaCode"
                    placeholder="输入右侧字符"
                    class="ios-input captcha-input"
                    @keyup.enter="handleRegister"
                  />
                  <img
                    v-if="captchaUrl"
                    :src="captchaUrl"
                    class="captcha-img"
                    @click="refreshCaptcha"
                    alt="点击刷新"
                    title="点击换一张"
                  />
                </div>
              </el-form-item>

              <el-button type="primary" class="submit-btn" :loading="loading" @click="handleRegister">
                创建账号
                <el-icon class="btn-icon"><Right /></el-icon>
              </el-button>
              <div class="switch-mode">
                已有账号？ <a href="#" @click.prevent="toggleMode">返回登录 →</a>
              </div>
            </el-form>
          </transition>
        </div>
      </div>
    </div>

    <div class="global-trust-note">
      登录即代表你同意服务条款与隐私保护说明 · 你的简历与专属 API 密钥均受加密保护
    </div>
  </div>
</template>

<style scoped>
.page-container {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100vh;
  min-height: 700px;
  overflow: auto;
  background-color: #f2f2f7;
  align-items: center;
  justify-content: center;
}

/* Apple 流体极光背景呼吸光晕 */
.ambient-orb {
  position: fixed;
  border-radius: 50%;
  filter: blur(76px);
  pointer-events: none;
  z-index: 0;
  opacity: 0.55;
  animation: orbFloat 18s ease-in-out infinite alternate;
}
.orb-1 {
  width: 440px;
  height: 440px;
  left: -90px;
  top: -80px;
  background: radial-gradient(circle, rgba(0, 122, 255, 0.34), transparent 70%);
}
.orb-2 {
  width: 500px;
  height: 500px;
  right: -120px;
  bottom: -110px;
  background: radial-gradient(circle, rgba(88, 86, 214, 0.28), transparent 70%);
  animation-delay: -6s;
}
.orb-3 {
  width: 340px;
  height: 340px;
  right: 24%;
  top: 10%;
  background: radial-gradient(circle, rgba(48, 176, 199, 0.24), transparent 70%);
  animation-delay: -11s;
}

@keyframes orbFloat {
  0% { transform: translate(0, 0) scale(1); }
  100% { transform: translate(28px, -22px) scale(1.08); }
}

.main-card {
  position: relative;
  z-index: 1;
  width: 1040px;
  max-width: 94vw;
  min-height: 600px;
  background: rgba(255, 255, 255, 0.84);
  backdrop-filter: saturate(190%) blur(32px);
  -webkit-backdrop-filter: saturate(190%) blur(32px);
  border: 0.5px solid rgba(255, 255, 255, 0.9);
  border-radius: 30px;
  box-shadow: 0 28px 68px rgba(0, 0, 0, 0.085), 0 2px 8px rgba(0, 0, 0, 0.04);
  display: flex;
  overflow: hidden;
  flex-shrink: 0;
  margin-top: auto;
  margin-bottom: 26px;
  animation: iosSpringFadeUp 0.52s var(--ios-spring) both;
}

/* iOS 经典密码错误左右轻微摇晃动效 */
.main-card.ios-shake {
  animation: iosShake 0.42s cubic-bezier(0.36, 0.07, 0.19, 0.97) both;
}

.brand-side {
  flex: 0 0 49%;
  background: linear-gradient(145deg, rgba(0, 122, 255, 0.08) 0%, rgba(88, 86, 214, 0.06) 100%);
  display: flex;
  align-items: flex-start;
  justify-content: center;
  position: relative;
  border-right: 0.5px solid rgba(60, 60, 67, 0.1);
  padding: 58px 38px 40px;
}

.brand-content {
  position: relative;
  z-index: 1;
  max-width: 390px;
  width: 100%;
}

.brand-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}

.slogan {
  font-size: 15.5px;
  color: rgba(60, 60, 67, 0.72);
  margin-bottom: 36px;
  line-height: 1.55;
}

.feature-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.feature-card {
  background: rgba(255, 255, 255, 0.72);
  border: 0.5px solid rgba(255, 255, 255, 0.92);
  padding: 16px 18px;
  border-radius: 20px;
  display: flex;
  align-items: center;
  gap: 15px;
  backdrop-filter: blur(14px);
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.03);
  transition: transform 0.34s var(--ios-spring-bouncy), box-shadow 0.28s var(--ios-spring), background-color 0.2s ease;
}
.feature-card:hover {
  transform: translateY(-3px) scale(1.01);
  box-shadow: 0 12px 28px rgba(0, 122, 255, 0.09);
  background: rgba(255, 255, 255, 0.92);
}

.feature-icon {
  width: 42px;
  height: 42px;
  border-radius: 12px;
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  flex-shrink: 0;
  box-shadow: 0 6px 14px rgba(0, 0, 0, 0.12);
}
.icon-blue   { background: linear-gradient(180deg, #3395ff 0%, #007aff 100%); }
.icon-indigo { background: linear-gradient(180deg, #7472e8 0%, #5856d6 100%); }
.icon-green  { background: linear-gradient(180deg, #4cd964 0%, #34c759 100%); }

.feature-text h3 {
  margin: 0 0 3px 0;
  font-size: 15.5px;
  font-weight: 650;
  color: #1c1c1e;
}
.feature-text p {
  margin: 0;
  font-size: 12.8px;
  color: rgba(60, 60, 67, 0.68);
  line-height: 1.45;
}

.form-side {
  flex: 1;
  background: rgba(255, 255, 255, 0.68);
  padding: 58px 50px 30px;
  display: flex;
  flex-direction: column;
  justify-content: flex-start;
}

.form-header {
  margin-bottom: 22px;
  min-height: 58px;
}

.card-title {
  font-size: 27px;
  color: #1c1c1e;
  margin: 0 0 6px 0;
  font-weight: 750;
  letter-spacing: -0.025em;
}
.card-subtitle {
  margin: 0;
  font-size: 14px;
  color: rgba(60, 60, 67, 0.65);
}

.form-body {
  position: relative;
  min-height: 380px;
}

:deep(.el-form-item) {
  margin-bottom: 16px;
}
:deep(.el-form-item__label) {
  padding-bottom: 5px;
  line-height: 1.2;
  font-size: 13px;
  font-weight: 600;
  color: rgba(60, 60, 67, 0.78);
}
:deep(.ios-input .el-input__wrapper) {
  height: 46px;
  border-radius: 14px !important;
}
:deep(.ios-input .el-input__inner) {
  font-size: 15px;
  color: #1c1c1e;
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
  width: 122px;
  height: 46px;
  border-radius: 13px;
  cursor: pointer;
  border: 0.5px solid rgba(60, 60, 67, 0.14);
  transition: transform 0.24s var(--ios-spring-bouncy), opacity 0.2s ease;
  object-fit: cover;
}
.captcha-img:hover {
  opacity: 0.88;
}
.captcha-img:active {
  transform: scale(0.95);
}

.options {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 22px;
}
.forgot-link {
  font-size: 13.5px;
  color: var(--ios-blue);
  text-decoration: none;
  font-weight: 550;
}
.forgot-link:hover {
  text-decoration: underline;
}

.submit-btn {
  width: 100%;
  height: 48px;
  font-size: 16px;
  font-weight: 650 !important;
  border-radius: 14px !important;
  margin-top: 4px;
}
.btn-icon {
  margin-left: 6px;
  transition: transform 0.3s var(--ios-spring-bouncy);
}
.submit-btn:hover .btn-icon {
  transform: translateX(4px);
}

.switch-mode {
  margin-top: 18px;
  text-align: center;
  font-size: 14px;
  color: rgba(60, 60, 67, 0.68);
}
.switch-mode a {
  color: var(--ios-blue);
  text-decoration: none;
  font-weight: 650;
  padding: 4px 8px;
  border-radius: 8px;
  transition: background-color 0.2s ease;
}
.switch-mode a:hover {
  background: rgba(0, 122, 255, 0.08);
}

.global-trust-note {
  position: relative;
  z-index: 1;
  font-size: 12.5px;
  color: rgba(60, 60, 67, 0.52);
  text-align: center;
  line-height: 1.6;
  padding-bottom: 22px;
  flex-shrink: 0;
}

.slide-fade-enter-active {
  transition: opacity 0.38s var(--ios-spring), transform 0.42s var(--ios-spring-bouncy);
}
.slide-fade-leave-active {
  transition: opacity 0.16s ease, transform 0.18s ease;
}
.slide-fade-enter-from {
  transform: translateX(18px) scale(0.985);
  opacity: 0;
}
.slide-fade-leave-to {
  transform: translateX(-14px) scale(0.99);
  opacity: 0;
}

.fade-up-enter-active {
  transition: all 0.34s var(--ios-spring);
}
.fade-up-leave-active {
  transition: all 0.15s ease;
}
.fade-up-enter-from { opacity: 0; transform: translateY(8px); }
.fade-up-leave-to { opacity: 0; transform: translateY(-8px); }

@media (max-width: 880px) {
  .brand-side { display: none; }
  .main-card { width: 460px; }
  .form-side { padding: 44px 32px 28px; }
}
</style>
