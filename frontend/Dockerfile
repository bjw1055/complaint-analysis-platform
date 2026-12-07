# 8단계: frontend 이미지. Node로 화면을 빌드하고, nginx가 빌드 결과(정적 파일)를 내보낸다.
# 이미지 버전은 확인한 버전으로 고정한다 (Node는 이 PC와 같은 26.13.1).

# 1) 빌드: package-lock.json에 적힌 버전 그대로 설치하고 dist/를 만든다.
FROM node:26.13.1-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY index.html vite.config.js ./
COPY src ./src
RUN npm run build

# 2) 실행: nginx가 화면을 내보내고 /api 요청은 backend로 넘긴다.
FROM nginx:1.30-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
