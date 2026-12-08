import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
// 글꼴은 빌드 결과에 함께 넣는다 (인터넷 없이 시연해도 같은 글꼴로 보인다). OFL 라이선스.
import '@fontsource/ibm-plex-sans-kr/400.css'
import '@fontsource/ibm-plex-sans-kr/500.css'
import '@fontsource/ibm-plex-sans-kr/600.css'
import '@fontsource/ibm-plex-sans-kr/700.css'
import App from './App.jsx'
import './styles.css'

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
