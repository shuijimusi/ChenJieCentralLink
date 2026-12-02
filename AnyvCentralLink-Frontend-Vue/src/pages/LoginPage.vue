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
              <a-checkbox>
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
                  <a-menu :selected-keys="[language]" @click="({ key }: { key: string }) => changeLanguage(key)">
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
import { useRouter } from 'vue-router';
import { message } from 'ant-design-vue';
import { LockOutlined, UserOutlined } from '@ant-design/icons-vue';
import { authApi } from '../api';
import SettingsPopover from '../components/SettingsPopover.vue';
import '../styles/login-lite.css';

const router = useRouter();
const loading = ref(false);
const username = ref('');
const password = ref('');
const language = ref(localStorage.getItem('anyvcentrallink-language') || 'zh');

const changeLanguage = (value: string) => {
  language.value = value;
  localStorage.setItem('anyvcentrallink-language', value);
  document.documentElement.lang = value === 'en' ? 'en' : 'zh-CN';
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
    localStorage.setItem('anyvcentrallink-token', result.token);
    localStorage.setItem('anyvcentrallink-userName', result.user.username);
    localStorage.setItem('ZR-Token', result.token);
    message.success(`欢迎，${result.user.realname || result.user.username}`);
    router.replace('/');
  } catch (error) {
    message.error((error as Error).message);
  } finally {
    loading.value = false;
  }
};
</script>
