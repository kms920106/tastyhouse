package com.tastyhouse.infrastructure.jpa.member.persistence;

import java.util.List;
import java.util.Optional;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberGrade;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.member.port.out.write.MemberSavePort;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;
import com.tastyhouse.application.shared.port.out.UsernameConflictException;
import com.tastyhouse.infrastructure.jpa.shared.persistence.UniqueConstraintViolations;

import static com.tastyhouse.infrastructure.jpa.member.persistence.QMemberJpaEntity.memberJpaEntity;

@Repository
class MemberPersistenceAdapter implements MemberLoadPort, MemberSavePort {

    private static final String PHONE_NUMBER_UNIQUE_CONSTRAINT = "uk_member_phone_number_active";
    private static final String USERNAME_UNIQUE_CONSTRAINT = "username";

    private final JPAQueryFactory queryFactory;
    private final MemberJpaRepository memberJpaRepository;

    public MemberPersistenceAdapter(JPAQueryFactory queryFactory, MemberJpaRepository memberJpaRepository) {
        this.queryFactory = queryFactory;
        this.memberJpaRepository = memberJpaRepository;
    }

    @Override
    public Optional<Member> findById(MemberId memberId) {
        return memberJpaRepository.findById(memberId.value())
            .map(MemberMapper::toDomain);
    }

    @Override
    public Optional<Member> findByIdForUpdate(MemberId memberId) {
        MemberJpaEntity entity = queryFactory
            .selectFrom(memberJpaEntity)
            .where(memberJpaEntity.id.eq(memberId.value()))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        return Optional.ofNullable(entity).map(MemberMapper::toDomain);
    }

    @Override
    public Optional<Member> findByUsername(String username) {
        MemberJpaEntity entity = queryFactory
            .selectFrom(memberJpaEntity)
            .where(memberJpaEntity.username.eq(username))
            .fetchOne();
        return Optional.ofNullable(entity).map(MemberMapper::toDomain);
    }

    @Override
    public boolean existsByUsername(String username) {
        return queryFactory
            .selectOne()
            .from(memberJpaEntity)
            .where(memberJpaEntity.username.eq(username))
            .fetchFirst() != null;
    }

    @Override
    public boolean existsByNickname(String nickname) {
        return queryFactory
            .selectOne()
            .from(memberJpaEntity)
            .where(memberJpaEntity.nickname.eq(nickname))
            .fetchFirst() != null;
    }

    @Override
    public Optional<Member> findByNickname(String nickname) {
        MemberJpaEntity entity = queryFactory
            .selectFrom(memberJpaEntity)
            .where(memberJpaEntity.nickname.eq(nickname))
            .fetchOne();
        return Optional.ofNullable(entity).map(MemberMapper::toDomain);
    }

    @Override
    public boolean existsByPhoneNumberAndStatusNot(String phoneNumber, MemberStatus memberStatus) {
        return queryFactory
            .selectOne()
            .from(memberJpaEntity)
            .where(
                memberJpaEntity.phoneNumber.value.eq(phoneNumber),
                memberJpaEntity.memberStatus.ne(memberStatus.name())
            )
            .fetchFirst() != null;
    }

    @Override
    public Optional<Member> findByPhoneNumberAndStatusNot(String phoneNumber, MemberStatus memberStatus) {
        MemberJpaEntity entity = queryFactory
            .selectFrom(memberJpaEntity)
            .where(
                memberJpaEntity.phoneNumber.value.eq(phoneNumber),
                memberJpaEntity.memberStatus.ne(memberStatus.name())
            )
            .fetchOne();
        return Optional.ofNullable(entity).map(MemberMapper::toDomain);
    }

    @Override
    public List<Long> findIdsByGradeNot(MemberGrade grade) {
        return queryFactory.select(memberJpaEntity.id)
            .from(memberJpaEntity)
            .where(memberJpaEntity.memberGrade.ne(grade.name()))
            .fetch();
    }

    @Override
    public long bulkUpdateGrade(List<Long> memberIds, MemberGrade grade) {
        return queryFactory.update(memberJpaEntity)
            .set(memberJpaEntity.memberGrade, grade == null ? null : grade.name())
            .where(memberJpaEntity.id.in(memberIds))
            .execute();
    }

    @Override
    public Member save(Member member) {
        if (member.getId() == null) {
            MemberJpaEntity saved = memberJpaRepository.save(MemberMapper.toEntity(member));
            return MemberMapper.toDomain(saved);
        }

        MemberJpaEntity entity = memberJpaRepository.findById(member.getId())
            .orElseThrow(() -> new IllegalStateException("존재하지 않는 회원입니다: " + member.getId()));
        MemberMapper.applyChanges(entity, member);
        return MemberMapper.toDomain(entity);
    }

    @Override
    public Member saveImmediately(Member member) {
        try {
            Member saved = save(member);
            memberJpaRepository.flush();
            return saved;
        } catch (DataIntegrityViolationException e) {
            if (UniqueConstraintViolations.isViolationOf(e, PHONE_NUMBER_UNIQUE_CONSTRAINT)) {
                throw new UniqueConstraintConflictException("회원 휴대폰 번호 유니크 제약 충돌", e);
            }
            if (UniqueConstraintViolations.isViolationOf(e, USERNAME_UNIQUE_CONSTRAINT)) {
                throw new UsernameConflictException("회원 아이디 유니크 제약 충돌", e);
            }
            throw e;
        }
    }
}
