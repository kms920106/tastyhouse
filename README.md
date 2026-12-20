# tastyhouse

## 클론 후 1회 설정

```bash
git config core.hooksPath .githooks
```

결제·인가 경로를 바꾼 커밋은 통합 테스트 통과 기록이 있어야 하는데, 이를 커밋 시점에 검사하는 pre-commit 훅이 이 설정을 해야 동작하기 때문입니다.

## 변경을 올리는 방법

main은 보호돼 있어 직접 push할 수 없습니다(관리자 포함). 작업마다 `{type}/{slug}` 브랜치를 만들고 PR을 올리면, CI(`integration`)가 통과한 뒤 squash merge할 수 있습니다. 상세는 `docs/workflow/README.md`의 "PR과 merge" 절에 있습니다.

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
