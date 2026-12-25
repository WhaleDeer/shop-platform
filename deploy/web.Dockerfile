FROM node:22-alpine AS build
RUN corepack enable && corepack prepare pnpm@12.18.0 --activate
WORKDIR /web
COPY web/package.json web/pnpm-lock.yaml web/pnpm-workspace.yaml ./
COPY web/packages ./packages
COPY web/apps ./apps
RUN pnpm install --frozen-lockfile
RUN pnpm -r build

FROM nginx:1.27-alpine
COPY --from=build /web/apps/web-user/dist /usr/share/nginx/html
COPY --from=build /web/apps/web-admin/dist /usr/share/nginx/html/admin
