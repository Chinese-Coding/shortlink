# CI 镜像名改为 chinese-coding

## 背景

`.github/workflows/docker-build.yml` 把镜像名写死为 `ghcr.io/haotangyuan/shortlink`，而仓库属于 GitHub 账号 `Chinese-Coding`。CI 用 `GITHUB_TOKEN` 推送，`GITHUB_TOKEN` 只能往仓库所属账号的命名空间推包，所以推送步骤一直失败：

```
failed to push ghcr.io/haotangyuan/shortlink:main: denied: permission_denied: The requested installation does not exist.
```

该工作流在 main 上运行过 7 次（2026-11-27 至 2026-12-17），全部失败，失败点都在推送镜像；Maven 构建和测试在 CI 中是通过的。

## 方案

- `IMAGE_NAME` 改为 `chinese-coding/shortlink`。GHCR 的镜像名必须小写，所以不能写成 `Chinese-Coding/shortlink`。
- 不需要在 Docker Hub 或其他平台注册账号，也不需要新增密钥：`ghcr.io` 是 GitHub 自带的镜像仓库，工作流已有的 `permissions: packages: write` 和 `GITHUB_TOKEN` 登录足够。首次推送时 package 会自动创建。
- 触发条件不变：推送 main、打 `v*` 标签、手动触发。

## 影响范围

- `.github/workflows/docker-build.yml`：`IMAGE_NAME`。
- `.env.example`、`CLAUDE.md`、`docker/docker-compose.yml` 的注释：镜像地址。
- `notebook/dev/2026-12-17-Compose应用镜像改用本地名.md`：加一条指向本文的说明，正文按历史原样保留。
- 不涉及 Java/Kotlin 代码、数据库、应用配置。Compose 的默认值仍是 `shortlink:local` 且不拉取，服务器部署方式不变。

## 测试

- 工作流 YAML 解析通过，`IMAGE_NAME` 为 `chinese-coding/shortlink`。
- `docker compose config` 解析结果与改动前一致（只改了注释）。
- 未验证：镜像推送本身要等工作流实际运行才能确认。

## 遗留问题

- package 首次推送后默认是私有的。要让其他人免登录 `docker pull`，需要在 GitHub 的 Packages 页面把它的可见性改为 Public。
- 工作流使用的 `actions/cache@v3`、`actions/setup-java@v3`、`docker/*@v5` 等已提示弃用（Node.js 20），后续应升级版本。
- 每次合并到 main 都会更新 `:latest`。如果不想每次合并都发布镜像，需要把触发条件改为只在打标签或手动触发时推送。
