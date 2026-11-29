<script setup lang="ts">
import { ref } from "vue";
import { useRouter, useRoute } from "vue-router";
import { login } from "../session";
import { errorText } from "../ui";
import Icon from "../components/Icon.vue";
import {
  isMobilePhone,
  phoneErrorMessage,
  phoneInputError,
  phoneInputValue,
} from "../phone";
const username = ref(""),
  mobile = ref(""),
  password = ref(""),
  busy = ref(false),
  error = ref(""),
  phoneError = ref(""),
  mode = ref<"USERNAME" | "PHONE">("USERNAME");
const router = useRouter(),
  route = useRoute();
function selectMode(next: typeof mode.value) {
  if (mode.value === next) return;
  mode.value = next;
  error.value = "";
  phoneError.value = next === "PHONE" ? phoneInputError(mobile.value) : "";
}
async function submit() {
  if (busy.value) return;
  error.value = "";
  phoneError.value = "";
  const identifier = (
    mode.value === "PHONE" ? mobile.value : username.value
  ).trim();
  if (mode.value === "PHONE" && !isMobilePhone(identifier)) {
    phoneError.value = phoneErrorMessage(identifier, "请输入11位已绑定手机号");
    return;
  }
  if (!identifier) {
    error.value = "请输入宿管账号";
    return;
  }
  if (!password.value) {
    error.value = "请输入登录密码";
    return;
  }
  busy.value = true;
  try {
    await login(
      identifier,
      password.value,
      mode.value === "PHONE" ? "PHONE" : "USERNAME",
    );
    password.value = "";
    const target =
      typeof route.query.redirect === "string" &&
      route.query.redirect.startsWith("/") &&
      !route.query.redirect.startsWith("//")
        ? route.query.redirect
        : "/dashboard";
    await router.replace(target);
  } catch (e) {
    error.value = errorText(e);
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <main id="main-content" class="login-page">
    <section class="login-story">
      <a class="brand" href="/">寓见</a>
      <div>
        <h1>
          学生公寓
          <br />
          综合服务平台
        </h1>
      </div>
      <figure>
        <img
          width="1200"
          height="801"
          decoding="async"
          src="/assets/images/campus-courtyard.jpg"
          alt="庭院树影与暖色建筑，校园生活氛围示意"
        />
        <figcaption>
          校园生活氛围示意 ·
          <a href="/assets/images/SOURCES.md" target="_blank">图片来源与许可</a>
        </figcaption>
      </figure>
    </section>
    <section class="login-form">
      <form novalidate @submit.prevent="submit">
        <h2>宿管登录</h2>
        <p class="muted">学生请使用鸿蒙端登录。</p>
        <div class="theme-switch" aria-label="登录方式">
          <button
            type="button"
            :aria-pressed="mode === 'USERNAME'"
            :disabled="busy"
            @click="selectMode('USERNAME')"
          >
            账号
          </button>
          <button
            type="button"
            :aria-pressed="mode === 'PHONE'"
            :disabled="busy"
            @click="selectMode('PHONE')"
          >
            手机号
          </button>
        </div>
        <label v-if="mode === 'PHONE'">
          手机号
          <input
            :value="mobile"
            name="username"
            type="tel"
            inputmode="numeric"
            autocomplete="username"
            placeholder="请输入11位已绑定手机号"
            aria-required="true"
            :aria-invalid="!!phoneError"
            :aria-describedby="phoneError ? 'login-phone-error' : undefined"
            @input="
              mobile = phoneInputValue($event);
              phoneError = phoneInputError(mobile);
              error = '';
            "
          />
          <small
            v-if="phoneError"
            id="login-phone-error"
            class="field-error"
            role="alert"
          >
            {{ phoneError }}
          </small>
        </label>
        <label v-else>
          学校账号
          <input
            v-model="username"
            @input="error = ''"
            name="username"
            required
            autocomplete="username"
            maxlength="80"
            placeholder="请输入宿管账号"
          />
        </label>
        <label>
          密码
          <input
            v-model="password"
            @input="error = ''"
            name="password"
            type="password"
            required
            autocomplete="current-password"
            maxlength="128"
            placeholder="请输入登录密码"
          />
        </label>
        <div v-if="error" class="error-banner" role="alert">
          {{ error }}
        </div>
        <button class="btn primary full" type="submit" :disabled="busy">
          {{ busy ? "正在验证…" : "登录管理端" }}
          <Icon name="arrow" />
        </button>
        <div class="button-row login-links">
          <RouterLink to="/password-recovery">忘记密码</RouterLink>
        </div>
      </form>
    </section>
  </main>
</template>
