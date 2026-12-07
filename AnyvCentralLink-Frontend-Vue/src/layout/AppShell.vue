<template>
  <a-layout style="height: 100%">
    <a-layout-header class="_header_11y43_111">
      <div class="_leftSection_11y43_141">
        <button
          type="button"
          class="_menuToggle_11y43_122"
          aria-label="打开服务中心"
          title="打开服务中心"
          style="background: #0070f3"
          @click="serviceOpen = true"
        >
          <MenuOutlined style="font-size: 20px; color: #fff" />
        </button>
        <img class="_logo_11y43_134" alt="AIWAY" src="/static/img/aiway-logo.png" />
      </div>

      <div ref="navRef" class="_navFields_11y43_153">
        <div class="_navIndicatorBg_11y43_183" :style="indicatorStyle" />
        <div class="_navIndicatorBar_11y43_194" :style="indicatorStyle" />
        <button
          v-for="nav in navs"
          :key="nav.key"
          :ref="(el) => (btnRefs[nav.key] = el as HTMLButtonElement)"
          type="button"
          :class="
            nav.key === activeNav
              ? '_navFieldWrapper_11y43_205 _navFieldWrapperActive_11y43_230'
              : '_navFieldWrapper_11y43_205'
          "
          @click="goNav(nav)"
        >
          <div :class="nav.key === activeNav ? '_navField_11y43_153 _navFieldActive_11y43_233' : '_navField_11y43_153'">
            <span :class="nav.key === activeNav ? '_navFieldIcon_11y43_237 _navFieldIconActive_11y43_248' : '_navFieldIcon_11y43_237'">
              <component :is="nav.icon" />
            </span>
            <span class="_navFieldText_11y43_251">{{ nav.label }}</span>
          </div>
        </button>
      </div>

      <div class="_rightSection_11y43_271">
        <div class="_messageSection_11y43_266">
          <a-popover trigger="click" placement="bottom" :arrow="false" :overlay-style="{ padding: 0 }">
            <template #content>
              <div class="_messageContainer_11y43_314">
                <div class="_messageHeader_11y43_317" style="border-bottom-color: var(--tz-color-border-secondary)">
                  <span>我的未读消息</span>
                </div>
                <div class="_messageContent_11y43_325">
                  <div class="_emptyMessage_11y43_329">
                    <img class="_emptyMessageImg_11y43_340" src="/static/img/live-empty-1.png" alt="" />
                    <span class="_emptyMessageText_11y43_344">暂无消息</span>
                  </div>
                </div>
                <div class="_messageFooter_11y43_395" style="border-top-color: var(--tz-color-border-secondary)">
                  <a-button type="link" @click="message.info('消息中心为复刻演示')">查看全部消息</a-button>
                </div>
              </div>
            </template>
            <button type="button" class="_iconButton_11y43_278" aria-label="我的未读消息" title="我的未读消息">
              <span class="ant-badge">
                <svg width="18" height="18" viewBox="0 0 16 16" fill="none" xmlns="http://www.w3.org/2000/svg" class="_badge_11y43_742">
                  <path
                    d="M14 12.6668C14 12.6668 12 11.0002 12 6.3335C12 4.12436 10.2091 2.3335 8 2.3335C7.15333 2.3335 4.10965 2.87175 4 6.33349M14 12.6668H2C2 12.6668 3.86423 10.6198 4 6.33349"
                    stroke="currentColor"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                  <path d="M6 12.6665H10C10 13.7711 9.10457 14.6665 8 14.6665C6.89543 14.6665 6 13.7711 6 12.6665Z" stroke="currentColor" />
                </svg>
              </span>
            </button>
          </a-popover>
        </div>

        <div class="_organizationSection_11y43_401">
          <a-dropdown trigger="click" placement="bottom">
            <button type="button" class="ant-dropdown-trigger _headerChip_11y43_279" :aria-label="org.name">
              <svg width="28" height="28" viewBox="0 0 28 28" fill="none" xmlns="http://www.w3.org/2000/svg" class="_organizationIcon_11y43_415">
                <path
                  d="M2.40625 14.0547C2.40625 17.1368 3.63061 20.0927 5.80999 22.272C7.98937 24.4514 10.9452 25.6758 14.0273 25.6758C17.1094 25.6758 20.0653 24.4514 22.2447 22.272C24.4241 20.0927 25.6484 17.1368 25.6484 14.0547C25.6484 10.9726 24.4241 8.01671 22.2447 5.83733C20.0653 3.65796 17.1094 2.43359 14.0273 2.43359C10.9452 2.43359 7.98937 3.65796 5.80999 5.83733C3.63061 8.01671 2.40625 10.9726 2.40625 14.0547Z"
                  fill="currentColor"
                  fill-opacity="0.1"
                />
                <path
                  d="M14 8.14673C11.3417 8.14673 8.99613 9.95552 8.19141 12.4545V16.2738C8.99832 18.7731 11.3428 20.5813 14.1094 20.5813H19.6698C19.7629 20.5815 19.8523 20.5448 19.9185 20.4792C19.9846 20.4136 20.022 20.3244 20.0225 20.2313L18.8336 18.4069C19.368 17.7846 19.7734 17.0624 20.0263 16.282V12.4479C19.2186 9.95306 16.8758 8.14673 14.1094 8.14673Z"
                  fill="currentColor"
                />
              </svg>
              <span class="_organizationText_11y43_421">{{ org.name }}</span>
              <CaretDownOutlined class="_dropdownIcon_11y43_435" />
            </button>
            <template #overlay>
              <a-menu style="min-width: 197px">
                <a-menu-item @click="message.info(`当前组织：${org.name}`)">{{ org.name }}</a-menu-item>
              </a-menu>
            </template>
          </a-dropdown>
        </div>

        <div class="_userSection_11y43_439">
          <a-popover
            trigger="click"
            placement="bottomRight"
            :arrow="false"
            overlay-class-name="_userCardPopover_11y43_745"
            :overlay-style="{ padding: 0 }"
          >
            <template #content>
              <div class="_userCard_11y43_567">
                <div class="_userCardTop_11y43_573" style="background-image: url(/static/img/user_header-DpWj-3dW.svg)">
                  <div class="_userAvatar_11y43_599">
                    <img src="/static/img/live-userimg-1.png" alt="" style="width: 40px; height: 40px; border-radius: 50%; object-fit: cover" />
                  </div>
                  <div class="_userTopText_11y43_614">
                    <div class="_userTopName_11y43_619">Hi ! {{ loginUserName }}~</div>
                  </div>
                </div>
                <div class="_userCardBody_11y43_646">
                  <div class="_userInfoTitle_11y43_649">个人信息</div>
                  <div class="_userInfoList_11y43_656">
                    <div v-for="row in userRows" :key="row[0]" class="_userInfoRow_11y43_664">
                      <span class="_userInfoLabel_11y43_667">{{ row[0] }}</span>
                      <span class="_userInfoValue_11y43_673" :title="row[1]">{{ row[1] }}</span>
                    </div>
                  </div>
                </div>
                <div class="_userCardFooter_11y43_682">
                  <div class="_footerAction_11y43_689 _actionPrimary_11y43_729" @click="message.info('修改密码为复刻演示')">
                    <span class="_footerActionIcon_11y43_699 _footerActionIconChangePass_11y43_713" />
                    修改密码
                  </div>
                  <div class="_footerDivider_11y43_724" />
                  <div class="_footerAction_11y43_689 _actionDanger_11y43_732" @click="logout">
                    <span class="_footerActionIcon_11y43_699 _footerActionIconLogout_11y43_717" />
                    退出登录
                  </div>
                </div>
              </div>
            </template>
            <button type="button" class="_headerChip_11y43_279" :aria-label="loginUserName">
              <svg width="28" height="28" viewBox="0 0 28 28" fill="none" xmlns="http://www.w3.org/2000/svg" class="_userIcon_11y43_444">
                <path
                  d="M2.40625 14.0547C2.40625 17.1368 3.63061 20.0927 5.80999 22.272C7.98937 24.4514 10.9452 25.6758 14.0273 25.6758C17.1094 25.6758 20.0653 24.4514 22.2447 22.272C24.4241 20.0927 25.6484 17.1368 25.6484 14.0547C25.6484 10.9726 24.4241 8.01671 22.2447 5.83733C20.0653 3.65796 17.1094 2.43359 14.0273 2.43359C10.9452 2.43359 7.98937 3.65796 5.80999 5.83733C3.63061 8.01671 2.40625 10.9726 2.40625 14.0547Z"
                  fill="currentColor"
                  fill-opacity="0.1"
                />
                <path
                  d="M14 8.14673C11.3417 8.14673 8.99613 9.95552 8.19141 12.4545V16.2738C8.99832 18.7731 11.3428 20.5813 14.1094 20.5813H19.6698C19.7629 20.5815 19.8523 20.5448 19.9185 20.4792C19.9846 20.4136 20.022 20.3244 20.0225 20.2313L18.8336 18.4069C19.368 17.7846 19.7734 17.0624 20.0263 16.282V12.4479C19.2186 9.95306 16.8758 8.14673 14.1094 8.14673Z"
                  fill="currentColor"
                />
              </svg>
              <span class="_userText_11y43_450">{{ loginUserName }}</span>
              <CaretDownOutlined class="_dropdownIcon_11y43_435" />
            </button>
          </a-popover>
        </div>

        <SettingsPopover />
      </div>
    </a-layout-header>

    <a-layout style="flex: 1; min-height: 0; display: flex; flex-direction: row">
      <div class="_siderWrapper_gj45m_206">
        <aside
          class="ant-layout-sider ant-layout-sider-light _siderContainer_gj45m_225 sidermenuChange"
          style="height: 100%; overflow-y: auto; flex: 0 0 211px; max-width: 211px; min-width: 211px; width: 211px"
        >
          <div class="ant-layout-sider-children">
            <div style="display: block">
              <div class="_siderTitleWrapper_gj45m_122">
                <div class="_siderTitleContainer_gj45m_111">
                  <div class="_siderTitle_gj45m_111">
                    <div class="_siderLabel_gj45m_160">{{ sectionTitle }}</div>
                  </div>
                </div>
              </div>
              <a-menu
                mode="inline"
                :items="menuItems"
                :selected-keys="[selectedKey]"
                style="padding-bottom: 8px"
                @click="onMenuClick"
              />
            </div>
          </div>
        </aside>
      </div>

      <main class="ant-layout-content" style="display: flex; flex: 1; min-width: 0; overflow: hidden">
        <main class="ant-layout-content page-content" style="display: flex; flex: 1; min-width: 0; width: 100%; overflow: auto">
          <router-view />
        </main>
      </main>
    </a-layout>

    <a-drawer :open="serviceOpen" placement="left" :width="660" :title="null" @close="serviceOpen = false" />
  </a-layout>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { clearToken } from '../utils/tokenStorage';
import { useRoute, useRouter } from 'vue-router';
import { message } from 'ant-design-vue';
import { CaretDownOutlined, MenuOutlined } from '@ant-design/icons-vue';
import { authApi, organizationApi, type AuthUser } from '../api';
import { fallbackNavs, loadNavs, withFixedDataSpaceMenu, withRuoYiMenu, type NavItem } from './sysMenu';
import SettingsPopover from '../components/SettingsPopover.vue';

const route = useRoute();
const router = useRouter();

const user = ref<AuthUser | null>(null);
const org = reactive({ name: '', code: '' });
const loginUserName = computed(() => user.value?.realname || user.value?.username || '');
const serviceOpen = ref(false);
const navs = ref<NavItem[]>(fallbackNavs);
const navRef = ref<HTMLDivElement | null>(null);
const btnRefs = reactive<Record<string, HTMLButtonElement | null>>({});
const indicator = reactive({ left: 0, width: 0, visible: false });

// spec177：管理员是用户标记，展示时排在最前；历史残留的「管理员」角色不重复显示
const roleLabels = computed(() => {
  const roles = (user.value?.roles || []).filter((role) => role !== '管理员');
  return user.value?.admin ? ['管理员', ...roles] : roles;
});

const userRows = computed<[string, string][]>(() => [
  ['组织编码', org.code || '-'],
  ['账号', user.value?.username || '-'],
  ['姓名', user.value?.realname || user.value?.username || '-'],
  ['手机', user.value?.mobile || '-'],
  ['邮箱', user.value?.email || '-'],
  ['部门', user.value?.department || '-'],
  ['角色', roleLabels.value.length ? roleLabels.value.join('、') : '-'],
]);

const activeNav = computed(() => {
  const path = route.path;
  const byItem = navs.value.find((nav) =>
    nav.groups.some((group) => group.items.some((item) => item.path && (path === item.path || path.startsWith(`${item.path}/`)))),
  );
  if (byItem) return byItem.key;
  // 子页面（配置页、详情页、若依子页）没有独立菜单项，按一级路径段归到对应导航
  const segment = `/${path.split('/').filter(Boolean)[0] ?? ''}`;
  const segmentOf = (target?: string) => (target ? `/${target.split('/').filter(Boolean)[0] ?? ''}` : '');
  const bySegment = navs.value.find((nav) =>
    nav.groups.some((group) => group.items.some((item) => segmentOf(item.path) === segment)),
  );
  if (bySegment) return bySegment.key;
  const byPath = navs.value.find((nav) => nav.path && (path === nav.path || path.startsWith(`${nav.path}/`)));
  return byPath?.key ?? navs.value[0]?.key ?? '';
});

const currentNav = computed(() => navs.value.find((nav) => nav.key === activeNav.value) ?? navs.value[0]);
const sectionTitle = computed(() => currentNav.value?.label ?? '');
const groups = computed(() => currentNav.value?.groups ?? []);

const menuItems = computed(() =>
  groups.value.map((group) => ({
    type: 'group' as const,
    key: group.key,
    label: group.label,
    children: group.items.map((item) => ({
      key: item.key,
      icon: item.icon,
      label: item.label,
    })),
  })),
);

const selectedKey = computed(() => {
  const path = route.path;
  const all = navs.value.flatMap((nav) => nav.groups.flatMap((group) => group.items));
  const exact = all.find((item) => item.path === path || item.key === path);
  if (exact) return exact.key;
  const prefix = all
    .filter((item) => item.path && path.startsWith(item.path))
    .sort((a, b) => b.path.length - a.path.length)[0];
  return prefix?.key ?? path;
});

const indicatorStyle = computed(() => ({
  transform: `translateX(${indicator.left}px)`,
  width: `${indicator.width}px`,
  opacity: indicator.visible ? 1 : 0,
}));

const measureIndicator = () => {
  const el = btnRefs[activeNav.value];
  if (!el || !navRef.value) return;
  indicator.left = el.offsetLeft;
  indicator.width = el.offsetWidth;
  indicator.visible = true;
};

const goNav = (nav: NavItem) => {
  if (nav.path) router.push(nav.path);
};

const onMenuClick = ({ key }: { key: string }) => {
  if (key.startsWith('/')) router.push(key);
};

const logout = async () => {
  const username = localStorage.getItem('anyvcentrallink-userName') || '';
  try {
    await authApi.logout(username);
  } catch {
    // 登出接口异常时依然清理本地登录态
  }
  clearToken();
  localStorage.removeItem('ZR-Token');
  router.replace('/login');
};

let resizeObserver: ResizeObserver | null = null;

onMounted(() => {
  organizationApi.get().then((data) => {
    org.name = data.name || '';
    org.code = data.code || '';
  }).catch(() => undefined);

  const username = localStorage.getItem('anyvcentrallink-userName');
  if (username) {
    authApi.me(username).then((data) => (user.value = data)).catch(() => undefined);
  }

  loadNavs().then((data) => (navs.value = withRuoYiMenu(withFixedDataSpaceMenu(data)))).catch(() => (navs.value = withRuoYiMenu(fallbackNavs)));

  if (navRef.value) {
    resizeObserver = new ResizeObserver(() => measureIndicator());
    resizeObserver.observe(navRef.value);
  }
});

watch(activeNav, () => nextTick(measureIndicator), { immediate: true });

onBeforeUnmount(() => resizeObserver?.disconnect());
</script>

<style>
/* 左栏菜单项高度与参考产品（开发人员界面）一致，避免上下排版过松 */
.sidermenuChange .ant-menu {
  --ant-menu-item-height: 32px !important;
  padding-left: 0 !important;
  padding-right: 0 !important;
}
.sidermenuChange.ant-layout-sider {
  padding-left: 0 !important;
  padding-right: 0 !important;
}
.sidermenuChange .ant-layout-sider-children {
  padding-left: 0 !important;
}
.sidermenuChange .ant-menu-item,
.sidermenuChange .ant-menu-submenu-title {
  height: 32px !important;
  line-height: 32px !important;
  margin-inline: 0 !important;
  width: 100% !important;
  padding-inline: 20px !important;
  border-radius: 0 !important;
}
.sidermenuChange .ant-menu-item-group-title {
  padding-left: 20px !important;
}
</style>
