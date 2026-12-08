import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    // 백엔드 CORS는 화면 주소를 정확히 일치하는 것만 허용한다(app.cors.allowed-origins: localhost:5173 등).
    // 5173이 이미 쓰이고 있을 때 다른 포트(5174…)로 옮겨 뜨면, 그 주소에서는 로그인이 403 "Invalid CORS request"가 된다
    // → 옮기지 말고 "이미 사용 중"으로 멈추게 한다
    strictPort: true,
    // 개발 중 화면은 같은 출처의 /api를 부르고, 여기서 백엔드로 넘긴다 (src/api/client.js의 API_URL 참고)
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})
