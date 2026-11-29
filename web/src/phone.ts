export function isMobilePhone(value: string) {
  return /^1[3-9][0-9]{9}$/.test(value.trim());
}

export function phoneErrorMessage(
  value: string,
  emptyMessage = "请输入手机号",
): string {
  const raw = value.trim();
  if (!raw) return emptyMessage;
  if (/\D/.test(raw)) return "手机号仅支持输入纯数字";
  if (raw.length < 11) return `手机号不足11位（已输入${raw.length}位）`;
  if (raw.length > 11) return `手机号超过11位（已输入${raw.length}位）`;
  if (!isMobilePhone(raw)) return "手机号格式有误，须以13–19开头";
  return "";
}

export function phoneInputValue(event: Event): string {
  return (event.target as HTMLInputElement).value;
}

export function phoneInputError(value: string): string {
  const raw = value.trim();
  return /\D/.test(raw) || raw.length >= 11 ? phoneErrorMessage(raw) : "";
}
