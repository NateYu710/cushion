package com.cushion.sanction.dto;

import com.cushion.member.entity.Member;

public record PolicyAdminDTO(
    Long memberId,
    String name
) {

    public static PolicyAdminDTO from(Member member) {
        return new PolicyAdminDTO(member.getMemberId(), member.getName());
    }
}
