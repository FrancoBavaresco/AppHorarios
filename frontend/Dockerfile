# syntax=docker/dockerfile:1
# Imagen web de producción: compila la SPA y la sirve con Caddy (HTTPS automático + proxy /api).

FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
RUN npm run build

FROM caddy:2-alpine
COPY --from=build /app/dist /srv
# El Caddyfile se monta desde deploy/ (dominio y correo salen de variables de entorno)
EXPOSE 80 443 443/udp
