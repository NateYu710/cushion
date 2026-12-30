package com.cushion.ai;

import com.cushion.ai.dto.AiReplyRequest;
import com.cushion.ai.dto.AiResult;

public interface AiGateway {
    AiResult reply(AiReplyRequest request);   // "질문을 주면 결과를 돌려준다"는 약속
}
