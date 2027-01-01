-- 최대 선택 개수가 1 미만인 옵션 묶음을 NULL(제한 없음)로 바꾼다
-- 종류: 데이터 보정
-- 적용 시점: 배포 후.
-- 실행: 위에서부터 한 단계씩 실행하고 결과를 확인한다. 운영 DB에서 파일을 통째로 실행하지 않는다.
--       M1·M2 조회 → 0건이 아니면 B1·B2 → M1·M2가 0건인지 다시 확인

-- M1. 최대 선택 개수가 1 미만인 옵션 묶음 (연결된 메뉴마다 한 행)
SELECT g.id         AS option_group_id,
       g.name       AS option_group_name,
       g.group_type,
       g.is_required,
       g.is_multiple_select,
       g.min_select,
       g.max_select,
       g.is_visible,
       p.shop_id,
       p.id         AS product_id,
       p.name       AS product_name
FROM PRODUCT_OPTION_GROUP g
         LEFT JOIN PRODUCT_OPTION_GROUP_LINK l ON l.option_group_id = g.id
         LEFT JOIN PRODUCT p ON p.id = l.product_id
WHERE g.max_select < 1
ORDER BY p.shop_id, g.id, p.id;

-- M2. 공통 옵션 묶음
SELECT id, product_id, name, is_required, is_multiple_select, min_select, max_select, is_visible
FROM PRODUCT_COMMON_OPTION_GROUP
WHERE max_select < 1
ORDER BY id;

-- B1. 옵션 묶음 보정. 바뀐 행 수가 M1의 서로 다른 option_group_id 수와 같아야 한다.
UPDATE PRODUCT_OPTION_GROUP
SET max_select = NULL,
    updated_at = NOW()
WHERE max_select < 1;

-- B2. 공통 옵션 묶음 보정. 바뀐 행 수가 M2의 행 수와 같아야 한다.
UPDATE PRODUCT_COMMON_OPTION_GROUP
SET max_select = NULL,
    updated_at = NOW()
WHERE max_select < 1;
