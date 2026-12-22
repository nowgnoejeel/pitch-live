# 웹 컨테이너: Next.js standalone 산출물만 담아 이미지를 작게 유지한다.
# 태그는 정확한 버전으로 고정한다 (26-alpine 부동 태그가 가리키던 것, 2026-12-22 확인)
FROM node:26.15.1-alpine AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci

FROM node:26.15.1-alpine AS build
WORKDIR /app
# 브라우저가 직접 연결할 api 주소. 빌드 때 번들에 들어간다.
ARG NEXT_PUBLIC_API_BASE_URL=http://localhost:8080
ENV NEXT_PUBLIC_API_BASE_URL=$NEXT_PUBLIC_API_BASE_URL
COPY --from=deps /app/node_modules ./node_modules
COPY . .
RUN npm run build

FROM node:26.15.1-alpine AS run
WORKDIR /app
ENV NODE_ENV=production PORT=3000 HOSTNAME=0.0.0.0
COPY --from=build /app/.next/standalone ./
COPY --from=build /app/.next/static ./.next/static
COPY --from=build /app/public ./public
USER node
EXPOSE 3000
CMD ["node", "server.js"]
