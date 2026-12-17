# tastyhouse

## 클론 후 1회 설정

```bash
git config core.hooksPath .githooks
```

결제·인가 경로를 바꾼 커밋은 통합 테스트 통과 기록이 있어야 하는데, 이를 커밋 시점에 검사하는 pre-commit 훅이 이 설정을 해야 동작하기 때문입니다.

## Structure

```
docs/                문서
frontend/
  admin/             tastyhouse-admin
  web/               tastyhouse-web
  ceo/               tastyhouse-ceo
backend/
  api/               tastyhouse-api
```
