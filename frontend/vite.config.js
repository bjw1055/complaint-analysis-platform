import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// 개발 서버(5173)가 /api 요청을 backend로 넘긴다. 브라우저에는 같은 주소로 보여서 CORS 설정이 필요 없다.
// backend 주소를 바꾸려면 환경변수 BACKEND_URL을 준다 (기본 http://localhost:8080).
const backendUrl = process.env.BACKEND_URL ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': backendUrl,
    },
  },
})
