# 상담 답변 평가

질문을 AI에 보내고 답을 저장하는 도구다. 평가하는 순서와 기준은 [bot-eval/bot-eval.md](../../bot-eval/bot-eval.md), 사람 평가는 [human-eval/human-eval.md](../../human-eval/human-eval.md)를 따른다.

- 질문과 정답(골드셋), 저장한 답, 채점 결과는 이 브랜치에 넣지 않는다. 별도 브랜치 `eval/chatbot-goldset`에 있다. 골드셋이 없으면 `eval.run`은 멈춘다.
- **`wiki/`에 정답을 넣지 않는다.** AI에게는 질문과 앞 대화만 보낸다.

## 실행

`ai-server/`에서 실행한다. 실제 AI API를 부르므로 무료 한도를 쓴다.

```
.venv\Scripts\python -m eval.run --model gemini                    # 전체. 멈춰도 같은 명령으로 이어서 한다
.venv\Scripts\python -m eval.run --model gemini --retry-failed     # 답을 받지 못한 문항만 한 번 더
```

- `--model nemotron`이나 `glm`으로 바꾸면 `results/nemotron-1`처럼 따로 저장한다. 같은 모델을 새로 재려면 `--run gemini-2`처럼 이름을 준다.
- 한 문항을 30초까지 기다리고 재시도하지 않는다. 모든 결과를 합쳐 150번을 부르면 멈춘다. 늘리려면 `--max-calls`를 쓴다.
