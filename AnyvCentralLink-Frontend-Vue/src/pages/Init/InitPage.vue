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

          <form autocomplete="off" @submit.prevent="activate">
            <div class="lite-login-item">
              <a-input
                ref="orgInputRef"
                v-model:value="orgName"
                placeholder="请输入公司名称"
                :maxlength="60"
              >
                <template #prefix><ShopOutlined /></template>
              </a-input>
            </div>

            <div class="lite-login-item">
              <a-input
                ref="codeInputRef"
                v-model:value="activationCode"
                placeholder="请输入激活码"
              >
                <template #prefix><KeyOutlined /></template>
              </a-input>
            </div>

            <a-button class="lite-login-btn" type="primary" html-type="submit" :loading="submitting">
              激 活
            </a-button>
          </form>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { message } from 'ant-design-vue';
import { KeyOutlined, ShopOutlined } from '@ant-design/icons-vue';
import { systemApi } from '../../api';
import SettingsPopover from '../../components/SettingsPopover.vue';
import '../../styles/login-lite.css';

/** 激活页：与登录页共用同一套版式，左侧品牌图，右侧仅公司名称与激活码。 */
const props = defineProps<{ onDone?: () => void }>();

const orgName = ref('');
const activationCode = ref('');
const submitting = ref(false);
const orgInputRef = ref<any>(null);
const codeInputRef = ref<any>(null);

const activate = async () => {
  if (!orgName.value.trim()) {
    message.warning('请输入公司名称');
    orgInputRef.value?.focus?.();
    return;
  }
  if (!activationCode.value.trim()) {
    message.warning('请输入激活码');
    codeInputRef.value?.focus?.();
    return;
  }
  submitting.value = true;
  try {
    await systemApi.activate({ orgName: orgName.value.trim(), activationCode: activationCode.value.trim() });
    message.success('激活成功，请使用管理员账号登录');
    props.onDone?.();
  } catch (error) {
    message.error((error as Error).message);
  } finally {
    submitting.value = false;
  }
};

onMounted(() => orgInputRef.value?.focus?.());
</script>
