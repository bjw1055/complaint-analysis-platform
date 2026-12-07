// backend API 호출 (docs/design/API_SPEC.md).
// 로그인하면 받은 토큰을 localStorage에 두고, 로그인·회원가입을 뺀 요청마다 Authorization 헤더에 붙인다.
const TOKEN_KEY = 'accessToken'

export function getToken() {
  return localStorage.getItem(TOKEN_KEY)
}

export function saveToken(token) {
  localStorage.setItem(TOKEN_KEY, token)
}

export function clearToken() {
  localStorage.removeItem(TOKEN_KEY)
}

/** backend의 에러 응답({ code, message, fieldErrors }) */
export class ApiError extends Error {
  constructor(status, body) {
    super(body?.message ?? `요청을 처리하지 못했습니다 (${status})`)
    this.status = status
    this.code = body?.code
    this.fieldErrors = body?.fieldErrors ?? []
  }

  /** 화면에 보여 줄 문장. 입력 오류면 항목별 메시지를 이어 붙인다. */
  get displayMessage() {
    return this.fieldErrors.length ? this.fieldErrors.map((error) => error.message).join(' ') : this.message
  }
}

let onUnauthorized = () => {}

/**
 * 토큰이 없거나 만료·위조됐을 때(401) 할 일. App이 로그인 화면으로 돌아가게 등록한다.
 * handler는 에러 code(UNAUTHORIZED: 토큰 없음, INVALID_TOKEN: 만료·위조)를 받는다.
 */
export function setUnauthorizedHandler(handler) {
  onUnauthorized = handler
}

export async function api(path, { method = 'GET', body, params } = {}) {
  const query = params
    ? new URLSearchParams(Object.entries(params).filter(([, value]) => value !== undefined && value !== null && value !== '')).toString()
    : ''
  const headers = {}
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  // 로그인·회원가입에는 토큰을 붙이지 않는다. 다른 탭이 남긴 만료 토큰이 붙으면 backend가 먼저 토큰을 검사해
  // 비밀번호가 맞아도 401(INVALID_TOKEN)을 돌려주기 때문이다.
  const authRequest = path.startsWith('/auth/')
  const token = authRequest ? null : getToken()
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }

  const response = await fetch(`/api${path}${query ? `?${query}` : ''}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await response.text()
  let data = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    data = null
  }
  if (!response.ok) {
    // 로그인·회원가입이 아닌 요청이 401이면 로그인 화면으로 돌아간다. 로그인 실패(INVALID_CREDENTIALS)는 여기에 오지 않고,
    // 다른 탭에서 로그아웃해 토큰이 없어진 경우(UNAUTHORIZED)는 온다.
    if (response.status === 401 && !authRequest) {
      onUnauthorized(data?.code)
    }
    throw new ApiError(response.status, data)
  }
  return data
}
