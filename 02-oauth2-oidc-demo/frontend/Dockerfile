FROM node:22-alpine AS build
WORKDIR /app

ARG VITE_ISSUER=http://127.0.0.1:9000
ARG VITE_API_BASE_URL=http://127.0.0.1:9090
ARG VITE_CLIENT_ID=spa-client
ENV VITE_ISSUER=$VITE_ISSUER
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL
ENV VITE_CLIENT_ID=$VITE_CLIENT_ID

COPY package.json package-lock.json* ./
RUN npm ci || npm install

COPY . .
RUN npm run build

FROM nginx:1.27-alpine AS runtime
COPY --from=build /app/dist /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
