<script setup lang="ts">
import { clearTransientQuery } from "../composables/transientQuery";
import { ref, reactive, onMounted, watch } from "vue";
import { get, post, patch } from "../api/client";
import type { Model, Student, Residence } from "../api/types";
import { notify, errorText, dateTime, isoTime, localDateTime } from "../ui";
import Drawer from "../components/Drawer.vue";
import Pagination from "../components/Pagination.vue";
import LookupSelect from "../components/LookupSelect.vue";
import Icon from "../components/Icon.vue";
import { useLatestQuery } from "../composables/useLatestQuery";
import {
  isMobilePhone,
  phoneErrorMessage,
  phoneInputError,
  phoneInputValue,
} from "../phone";
import { useRoute, useRouter } from "vue-router";
const route = useRoute(),
  router = useRouter();
const buildingQuery = useLatestQuery(),
  buildings = ref<Model<"Building">[]>([]),
  buildingId = ref(""),
  occupancy = ref("");
const listQuery = useLatestQuery();
const historyQuery = useLatestQuery();
const { busy: historyBusy, error: historyError } = historyQuery;
const { busy, error } = listQuery;
const items = ref<Student[]>([]),
  history = ref<Residence[]>([]),
  page = ref(1),
  total = ref(0),
  q = ref(""),
  status = ref("");
const modal = ref<
    "student" | "history" | "checkin" | "transfer" | "checkout" | null
  >(null),
  selected = ref<Student>(),
  current = ref<Residence>(),
  saving = ref(false),
  dirty = ref(false),
  formError = ref(""),
  phoneError = ref("");
const studentForm = reactive<Model<"StudentRequest">>({
  studentNo: "",
  name: "",
  college: "",
  major: "",
  grade: "",
  className: "",
  phone: "",
  status: "ACTIVE",
});
const residenceForm = reactive({
  studentId: "",
  roomId: "",
  checkedInAt: "",
  targetRoomId: "",
  reason: "",
});
async function load() {
  await listQuery.run(
    (signal) =>
      get<Model<"StudentPage">>(
        "/students",
        {
          q: q.value,
          occupancy: occupancy.value,
          buildingId: buildingId.value,
          status: status.value,
          page: page.value,
          pageSize: 20,
        },
        signal,
      ),
    (r) => {
      items.value = r.items;
      total.value = r.total;
    },
  );
}
function search() {
  page.value = 1;
  void load();
}
function turn(p: number) {
  page.value = p;
  void load();
}
function edit(s?: Student) {
  if (s?.phone?.includes("*")) {
    notify("未入住学生资料仅可由档案创建宿管维护", "error");
    return;
  }
  historyQuery.cancel();
  selected.value = s;
  Object.assign(studentForm, {
    studentNo: s?.studentNo || "",
    name: s?.name || "",
    college: s?.college || "",
    major: s?.major || "",
    grade: s?.grade || "",
    className: s?.className || "",
    phone: s?.phone || "",
    status: s?.status || "ACTIVE",
    expectedVersion: s?.version,
  });
  dirty.value = false;
  formError.value = "";
  phoneError.value = "";
  modal.value = "student";
}
async function showHistory(
  s: Student,
  action: "history" | "transfer" | "checkout" = "history",
) {
  selected.value = s;
  history.value = [];
  current.value = undefined;
  formError.value = "";
  if (action === "history") modal.value = "history";
  else residenceAction(action, s);
  await historyQuery.run(
    (signal) =>
      get<Model<"ResidencePage">>(
        "/residences",
        {
          studentId: s.id,
          pageSize: 100,
        },
        signal,
      ),
    (result) => {
      history.value = result.items;
      current.value = result.items.find((r) => !r.checkedOutAt);
    },
  );
  if (modal.value === action && selected.value?.id === s.id)
    formError.value =
      historyQuery.error.value ||
      (action !== "history" && !current.value
        ? "未找到有效入住，请核对学生档案"
        : "");
}
function residenceAction(
  action: "checkin" | "transfer" | "checkout",
  s?: Student,
) {
  historyQuery.cancel();
  selected.value = s || selected.value;
  Object.assign(residenceForm, {
    studentId: selected.value?.id || "",
    roomId: "",
    checkedInAt: "",
    targetRoomId: "",
    reason: "",
  });
  dirty.value = false;
  formError.value = "";
  modal.value = action;
}
async function save(event?: SubmitEvent) {
  if (saving.value) return;
  formError.value = "";
  if (modal.value === "student") {
    const phone = studentForm.phone.trim();
    if (phone !== selected.value?.phone && !isMobilePhone(phone)) {
      phoneError.value = phoneErrorMessage(phone, "请输入学生联系电话");
      return;
    }
    if (!studentForm.studentNo || !studentForm.name || !studentForm.college) {
      formError.value = !studentForm.studentNo
        ? "请输入学生学号"
        : !studentForm.name
          ? "请输入学生姓名"
          : "请输入学生学院";
      return;
    }
    studentForm.phone = phone;
  } else if (
    modal.value === "checkin" &&
    (!residenceForm.studentId || !residenceForm.roomId)
  ) {
    formError.value = !residenceForm.studentId
      ? "请选择入住学生"
      : "请选择入住房间";
    return;
  } else if (modal.value === "transfer" && !residenceForm.targetRoomId) {
    formError.value = "请选择调入房间";
    return;
  }
  saving.value = true;
  formError.value = "";
  try {
    if (modal.value === "student") {
      if (selected.value)
        await patch(`/students/${selected.value.id}`, studentForm);
      else {
        const student = await post<Student>("/students", studentForm);
        if (
          event?.submitter?.getAttribute("value") === "checkin" &&
          studentForm.status === "ACTIVE"
        ) {
          residenceAction("checkin", student);
          notify("学生档案已保存");
          await load();
          return;
        }
      }
    } else if (modal.value === "checkin") {
      await post("/residences/check-in", {
        studentId: residenceForm.studentId,
        roomId: residenceForm.roomId,
        checkedInAt: isoTime(residenceForm.checkedInAt),
      });
    } else if (current.value) {
      if (modal.value === "transfer")
        await post(`/residences/${current.value.id}/transfer`, {
          targetRoomId: residenceForm.targetRoomId,
          reason: residenceForm.reason,
          expectedVersion: current.value.version,
        });
      else
        await post(`/residences/${current.value.id}/check-out`, {
          reason: residenceForm.reason,
          expectedVersion: current.value.version,
        });
    } else throw new Error("未找到有效入住，请重新打开学生入住记录");
    dirty.value = false;
    modal.value = null;
    notify("学生信息与入住记录已更新");
    await load();
  } catch (e) {
    formError.value = errorText(e);
  } finally {
    saving.value = false;
  }
}
watch(
  modal,
  (mode) => {
    if (mode !== "history") historyQuery.cancel();
  },
  { flush: "sync" },
);
watch(
  () => route.query.action,
  (action) => {
    if (action === "checkin") {
      selected.value = undefined;
      residenceAction("checkin");
    }
  },
  { immediate: true },
);
onMounted(() => {
  void load();
  void buildingQuery.run(
    (signal) =>
      get<Model<"BuildingPage">>("/buildings", { pageSize: 100 }, signal),
    (result) => (buildings.value = result.items),
  );
});
watch(
  modal,
  (current, previous) => {
    if (!current && previous)
      void clearTransientQuery(route, router, ["action"]);
  },
  { flush: "post" },
);
</script>
<template>
  <div class="page-heading">
    <div>
      <h1>学生入住</h1>
    </div>
    <div class="page-actions">
      <button
        class="btn"
        @click="
          selected = undefined;
          residenceAction('checkin');
        "
      >
        办理入住
      </button>
      <button class="btn primary" @click="edit()">
        <Icon name="plus" />
        新建学生档案
      </button>
    </div>
  </div>
  <p
    v-if="error || buildingQuery.error.value"
    class="error-banner"
    role="alert"
  >
    {{ error || buildingQuery.error.value }}
    <button @click="load">重新加载</button>
  </p>
  <section class="panel">
    <form class="filters" @submit.prevent="search">
      <label>
        姓名 / 学号 / 房号
        <input v-model="q" placeholder="姓名 / 学号 / 房号" />
      </label>
      <label>
        档案状态
        <select v-model="status" @change="search">
          <option value="">全部</option>
          <option value="ACTIVE">在校</option>
          <option value="INACTIVE">停用</option>
        </select>
      </label>
      <label>
        住宿状态
        <select v-model="occupancy" @change="search">
          <option value="">全部</option>
          <option value="ASSIGNED">已入住</option>
          <option value="UNASSIGNED">未入住</option>
        </select>
      </label>
      <label>
        所属楼栋
        <select v-model="buildingId" @change="search">
          <option value="">全部负责楼栋</option>
          <option v-for="b in buildings" :key="b.id" :value="b.id">
            {{ b.name }}
          </option>
        </select>
      </label>
      <button class="btn primary" :disabled="busy">查询</button>
      <button
        class="btn"
        type="button"
        @click="
          q = '';
          status = occupancy = buildingId = '';
          search();
        "
      >
        重置
      </button>
    </form>
    <p v-if="busy" class="panel-body loading">正在读取学生档案…</p>
    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th>学生</th>
            <th>院系 / 班级</th>
            <th>联系方式</th>
            <th>当前宿舍</th>
            <th>档案状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="s in items" :key="s.id">
            <td>
              <strong>{{ s.name }}</strong>
              <small class="num">{{ s.studentNo }}</small>
            </td>
            <td>
              {{ s.college }}
              <small>{{ s.major }} · {{ s.className || s.grade }}</small>
            </td>
            <td>{{ s.phone || "按权限隐藏" }}</td>
            <td>{{ s.roomId ? s.buildingName + " " + s.roomNo : "未入住" }}</td>
            <td>
              <span class="status" :class="s.status">
                {{ s.status === "ACTIVE" ? "在校" : "停用" }}
              </span>
            </td>
            <td>
              <div class="cell-actions">
                <button class="text-link" @click="showHistory(s)">
                  入住历史
                </button>
                <template v-if="s.roomId">
                  <button class="text-link" @click="showHistory(s, 'transfer')">
                    调宿
                  </button>
                  <button class="text-link" @click="showHistory(s, 'checkout')">
                    退宿
                  </button>
                </template>
                <button class="text-link" @click="edit(s)">编辑档案</button>
                <button
                  v-if="!s.roomId && s.status === 'ACTIVE'"
                  class="text-link"
                  @click="residenceAction('checkin', s)"
                >
                  入住
                </button>
              </div>
            </td>
          </tr>
          <tr v-if="!busy && !items.length">
            <td colspan="6" class="empty-state">
              没有匹配的学生档案，可调整关键词或新建档案。
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <Pagination
      :page="page"
      :page-size="20"
      :total="total"
      :busy="busy"
      @change="turn"
    />
  </section>
  <Drawer
    v-if="modal === 'student'"
    :title="selected ? '编辑学生档案' : '新建学生档案'"
    :busy="saving"
    :dirty="dirty"
    @close="modal = null"
  >
    <form class="form" @input="dirty = true" @submit.prevent="save">
      <fieldset class="form-fields" :disabled="saving">
        <label>
          学号 *
          <input
            v-model.trim="studentForm.studentNo"
            required
            maxlength="32"
            @invalid="formError = '请输入学生学号'"
            :readonly="!!selected"
          />
        </label>
        <label>
          姓名 *
          <input
            v-model.trim="studentForm.name"
            required
            maxlength="50"
            @invalid="formError = '请输入学生姓名'"
          />
        </label>
        <p v-if="!selected" class="form-note">
          新账号凭据由学校维护人员核验身份后单独发放，学生首次登录需设置自己的密码。
        </p>
        <label>
          学院 *
          <input
            v-model.trim="studentForm.college"
            required
            maxlength="100"
            @invalid="formError = '请输入学生学院'"
          />
        </label>
        <label>
          专业
          <input v-model.trim="studentForm.major" maxlength="100" />
        </label>
        <div class="form-row">
          <label>
            年级
            <input
              v-model.trim="studentForm.grade"
              maxlength="20"
              placeholder="例如 2024"
            />
          </label>
          <label>
            班级
            <input v-model.trim="studentForm.className" maxlength="80" />
          </label>
        </div>
        <label>
          联系电话 *
          <input
            v-model="studentForm.phone"
            type="tel"
            inputmode="numeric"
            aria-required="true"
            :aria-invalid="!!phoneError"
            aria-describedby="student-phone-note"
            @input="
              studentForm.phone = phoneInputValue($event);
              phoneError = phoneInputError(studentForm.phone);
            "
          />
          <small
            id="student-phone-note"
            :class="{ 'field-error': phoneError }"
            aria-live="polite"
          >
            {{ phoneError || "新增或修改时填写11位手机号。" }}
          </small>
        </label>
        <label>
          档案状态
          <select v-model="studentForm.status">
            <option value="ACTIVE">在校</option>
            <option value="INACTIVE">停用</option>
          </select>
        </label>
        <p v-if="formError" class="error-banner" role="alert">
          {{ formError }}
        </p>
        <button class="btn primary" :disabled="saving">
          {{ saving ? "正在保存…" : "保存学生档案" }}
        </button>
        <button
          v-if="!selected && studentForm.status === 'ACTIVE'"
          value="checkin"
          type="submit"
          class="btn"
          :disabled="saving"
        >
          保存并办理入住
        </button>
      </fieldset>
    </form>
  </Drawer>
  <Drawer
    v-if="modal === 'history' && selected"
    title="学生入住历史"
    :subtitle="selected.studentNo + ' · ' + selected.name"
    @close="modal = null"
  >
    <p v-if="formError" class="error-banner">{{ formError }}</p>
    <div class="info-note">
      当前宿舍：{{
        selected.roomId
          ? selected.buildingName + " " + selected.roomNo
          : "未入住"
      }}。调宿以原入住和目标入住一起完成，历史不会删除。
    </div>
    <p v-if="historyBusy" class="loading" role="status">正在读取入住历史…</p>
    <ol class="timeline">
      <li v-for="r in history" :key="r.id">
        <strong>{{ r.buildingName }} {{ r.roomNo }}</strong>
        <p>
          {{ dateTime(r.checkedInAt) }} —
          {{ r.checkedOutAt ? dateTime(r.checkedOutAt) : "当前在住" }}
        </p>
        <small>{{ r.reason || "办理入住" }}</small>
      </li>
    </ol>
    <p
      v-if="!historyBusy && !historyError && !history.length"
      class="empty-state"
    >
      暂无入住记录。
    </p>
    <template #footer>
      <button
        v-if="current && !historyBusy && !historyError"
        class="btn primary"
        @click="residenceAction('transfer')"
      >
        办理调宿
      </button>
      <button
        v-if="current && !historyBusy && !historyError"
        class="btn danger"
        @click="residenceAction('checkout')"
      >
        办理退宿
      </button>
      <button
        v-if="!current && !historyBusy && !historyError"
        class="btn primary"
        @click="residenceAction('checkin')"
      >
        办理入住
      </button>
    </template>
  </Drawer>
  <Drawer
    v-if="['checkin', 'transfer', 'checkout'].includes(modal || '')"
    :title="
      modal === 'checkin'
        ? '办理入住'
        : modal === 'transfer'
          ? '办理调宿'
          : '办理退宿'
    "
    :busy="saving"
    :dirty="dirty"
    @close="modal = null"
  >
    <form class="form" @input="dirty = true" @submit.prevent="save">
      <fieldset class="form-fields" :disabled="saving">
        <template v-if="modal === 'checkin'">
          <LookupSelect
            v-model="residenceForm.studentId"
            @update:model-value="dirty = true"
            kind="student"
            label="学生 *"
            available
            :initial-label="selected?.name"
          />
          <LookupSelect
            v-model="residenceForm.roomId"
            @update:model-value="dirty = true"
            kind="room"
            label="入住房间 *"
            available
          />
          <label>
            实际入住时间
            <input
              v-model="residenceForm.checkedInAt"
              type="datetime-local"
              :max="localDateTime()"
            />
            <small>留空使用办理时间，按北京时间保存。</small>
          </label>
        </template>
        <template v-else>
          <p v-if="historyBusy" role="status">正在核对当前入住记录…</p>
          <div v-else-if="current" class="info-note">
            {{ selected?.name }} · 当前入住 {{ current?.buildingName }}
            {{ current?.roomNo }}
          </div>
          <LookupSelect
            v-if="modal === 'transfer'"
            v-model="residenceForm.targetRoomId"
            @update:model-value="dirty = true"
            kind="room"
            label="目标宿舍 *"
            available
          />
          <label>
            {{ modal === "transfer" ? "调宿原因" : "退宿原因" }} *
            <textarea
              v-model.trim="residenceForm.reason"
              required
              minlength="2"
              maxlength="500"
            />
          </label>
          <p class="form-note">
            旧房间的报修记录保留原归属，退宿或调宿不会关闭未结工单。
          </p>
        </template>
        <p v-if="formError" class="error-banner" role="alert">
          {{ formError }}
        </p>
        <button
          class="btn primary"
          :disabled="
            saving || (modal !== 'checkin' && (historyBusy || !current))
          "
        >
          {{
            saving
              ? "正在办理…"
              : modal === "checkin"
                ? "确认入住"
                : modal === "transfer"
                  ? "确认调宿"
                  : "确认退宿"
          }}
        </button>
      </fieldset>
    </form>
  </Drawer>
</template>
