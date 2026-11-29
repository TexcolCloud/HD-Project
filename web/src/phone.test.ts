import { expect, it } from "vitest";
import { isMobilePhone, phoneErrorMessage, phoneInputError } from "./phone";
it("手机号按具体原因返回错误提示", () => {
  expect(isMobilePhone("13800000000")).toBe(true);
  expect(phoneErrorMessage("13800000000")).toBe("");
  expect(phoneErrorMessage("", "请输入联系电话")).toBe("请输入联系电话");
  expect(phoneErrorMessage("138abc")).toBe("手机号仅支持输入纯数字");
  expect(phoneErrorMessage("1380000")).toBe("手机号不足11位（已输入7位）");
  expect(phoneErrorMessage("12345678901")).toBe(
    "手机号格式有误，须以13–19开头",
  );
  for (const invalid of [
    "00000000000",
    "12345678901",
    "1380000000",
    "138000000000",
  ])
    expect(isMobilePhone(invalid)).toBe(false);
});
it("手机号超过11位时说明长度而不是号段", () => {
  expect(phoneErrorMessage("138000000000")).toBe(
    "手机号超过11位（已输入12位）",
  );
});
it("输入时提示非数字、过长和完整号码的号段错误", () => {
  expect(phoneInputError("1380000")).toBe("");
  expect(phoneInputError("138abc")).toBe("手机号仅支持输入纯数字");
  expect(phoneInputError("138000000000")).toBe("手机号超过11位（已输入12位）");
  expect(phoneInputError("12345678901")).toBe("手机号格式有误，须以13–19开头");
});
