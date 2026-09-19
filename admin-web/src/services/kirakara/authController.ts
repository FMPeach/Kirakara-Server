// @ts-ignore
/* eslint-disable */
import { request } from "@umijs/max";

/** 获取 SPA CSRF 令牌 GET /api/manage/auth/csrf */
export async function getCsrfToken(options?: { [key: string]: any }) {
  return request<API.CsrfTokenResponse>("/api/manage/auth/csrf", {
    method: "GET",
    ...(options || {}),
  });
}

/** 登录管理后台 POST /api/manage/auth/login */
export async function login(
  body: API.LoginRequest,
  options?: { [key: string]: any }
) {
  return request<API.CurrentUserResponse>("/api/manage/auth/login", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
    },
    data: body,
    ...(options || {}),
  });
}

/** 注销当前会话 POST /api/manage/auth/logout */
export async function logout(options?: { [key: string]: any }) {
  return request<any>("/api/manage/auth/logout", {
    method: "POST",
    ...(options || {}),
  });
}

/** 读取当前登录用户 GET /api/manage/auth/me */
export async function getCurrentUser(options?: { [key: string]: any }) {
  return request<API.CurrentUserResponse>("/api/manage/auth/me", {
    method: "GET",
    ...(options || {}),
  });
}
