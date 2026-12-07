<template>
  <div class="lite-login">
    <div class="lite-login-settings">
      <SettingsPopover />
    </div>

    <div class="lite-login-card">
      <div class="lite-login-img">
        <img src="/static/img/login-hero.png" alt="背景图片" />
      </div>

      <div class="lite-login-form">
        <div class="lite-login-form-inner">
          <div class="lite-login-title">AnyvCentralLink沃维中控集成平台</div>

          <form autocomplete="off" @submit.prevent="submit">
            <div class="lite-login-item">
              <a-input v-model:value="username" placeholder="用户名" autofocus>
                <template #prefix><UserOutlined /></template>
              </a-input>
            </div>

            <div class="lite-login-item">
              <a-input-password v-model:value="password" placeholder="密码">
                <template #prefix><LockOutlined /></template>
              </a-input-password>
            </div>

            <div class="lite-login-check">
              <a-checkbox v-model:checked="remember">
                <span>保持登录</span>
              </a-checkbox>
              <a-dropdown trigger="click">
                <span class="lite-login-lang" @click.prevent>
                  {{ language === 'en' ? 'English' : '中文（简体）' }}
                  <svg width="7" height="5" viewBox="0 0 7 5" fill="none" xmlns="http://www.w3.org/2000/svg">
                    <path d="M3.46411 4.5L6.92821 0H9.77516e-06L3.46411 4.5Z" fill="#919191" />
                  </svg>
                </span>
                <template #overlay>
                  <a-menu :selected-keys="[language]" @click="onMenuClick">
                    <a-menu-item key="zh">中文（简体）</a-menu-item>
                    <a-menu-item key="en">English</a-menu-item>
                  </a-menu>
                </template>
              </a-dropdown>
            </div>

            <a-button class="lite-login-btn" type="primary" html-type="submit" :loading="loading">
              登 录
            </a-button>
          </form>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { message } from 'ant-design-vue';
import { LockOutlined, UserOutlined } from '@ant-design/icons-vue';
import { authApi } from '../api';
import { saveToken } from '../utils/tokenStorage';
import { setToken } from '@ruoyi/utils/auth';
import SettingsPopover from '../components/SettingsPopover.vue';
import '../styles/login-lite.css';

const router = useRouter();
const route = useRoute();
const loading = ref(false);
const username = ref('');
const password = ref('');
const language = ref(localStorage.getItem('anyvcentrallink-language') || 'zh');
/** spec176：「保持登录」控制令牌存 localStorage 还是 sessionStorage，默认保持。 */
const remember = ref(localStorage.getItem('anyvcentrallink-remember') !== '0');

const changeLanguage = (value: string) => {
  language.value = value;
  localStorage.setItem('anyvcentrallink-language', value);
  document.documentElement.lang = value === 'en' ? 'en' : 'zh-CN';
};

/** a-menu 点击事件：取 key 作为语言标识。 */
const onMenuClick = ({ key }: { key: string | number }) => {
  changeLanguage(String(key));
};

const submit = async () => {
  const name = username.value.trim();
  if (!name) {
    message.warning('请输入用户名');
    return;
  }
  if (!password.value) {
    message.warning('请输入密码');
    return;
  }
  loading.value = true;
  try {
    const result = await authApi.login({ username: name, password: password.value });
    saveToken(result.token, remember.value);
    localStorage.setItem('anyvcentrallink-remember', remember.value ? '1' : '0');
    localStorage.setItem('anyvcentrallink-userName', result.user.username);
    // spec110：若依 / C# 请求层读 Cookie Admin-Token，这里同步一份同一枚签名 JWT
    setToken(result.token);
    message.success(`欢迎，${result.user.realname || result.user.username}`);
    router.replace('/');
  } catch (error) {
    message.error((error as Error).message);
  } finally {
    loading.value = false;
  }
};

// spec110/S462：URL 带 UserName 直连平台但换不到令牌（缺 ApiKey）时给出提示
if (route.query.runtime === '1') {
  message.warning('运行时直连未建立登录态：链接需带 ApiKey 参数，或请直接登录');
}
</script>
