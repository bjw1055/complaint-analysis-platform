# MSA 전환 순서 (8단계 이후, 선택)

최종 목표 구조는 `target-architecture.png`다. 아래 순서대로 하면 어느 단계에서 멈춰도 전체가 동작한다.

| 순서 | 작업 | 바뀌는 것 | 완료 확인 |
| --- | --- | --- | --- |
| 1 | user 모듈을 user-service로 분리 | users 테이블을 user_db로 이동, backend의 user Service 호출을 REST 호출로 교체 | 회원가입·로그인이 분리된 서비스로 동작 |
| 2 | API Gateway 추가 | Spring Cloud Gateway가 `/api/auth/**`, `/api/users/**` → user-service, 나머지 → backend(complaint-service)로 라우팅. JWT 검증을 게이트웨이로 이동 | frontend가 게이트웨이 주소 하나만 호출 |
| 3 | DB·계정 분리 | user_db·complaint_db와 서비스별 계정으로 분리 | 각 계정이 다른 서비스 DB에 접근 불가 |
| 4 | model-service 분리 (선택) | classify-service와 topic-service로 나눔 | 두 서비스가 각각 응답 |
| 5 | Kafka 도입 | analysis 모듈의 `@Async` 호출을 `analysis.requested` / `analysis.completed` 토픽으로 교체 | topic-service를 멈췄다 켜도 요청한 분석이 처리됨 |

## 지금부터 지켜야 쉬워지는 것

- 모듈 간 호출은 Service 인터페이스로만 한다. 그러면 1단계에서 그 구현만 REST 클라이언트로 바꾸면 된다.
- 테이블 소유 모듈을 지킨다 (DB_SCHEMA.md). 그러면 3단계에서 테이블을 그대로 옮길 수 있다.
- 사용자 정보는 JWT에서 꺼낸 user_id로만 다룬다. 게이트웨이가 생겨도 하위 서비스 코드는 그대로다.

## Kafka 단일 노드 설정 (5단계용)

apache/kafka 이미지는 기본 설정이 localhost로만 열려서 다른 컨테이너가 접속하지 못한다. KAFKA_ 환경변수를 하나라도 주면 기본값이 사라지므로 아래를 모두 지정한다.

```yaml
kafka:
  image: apache/kafka:3.8.0
  expose: ["9092"]
  environment:
    KAFKA_NODE_ID: 1
    KAFKA_PROCESS_ROLES: broker,controller
    KAFKA_LISTENERS: PLAINTEXT://:9092,CONTROLLER://:9093
    KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://kafka:9092
    KAFKA_CONTROLLER_LISTENER_NAMES: CONTROLLER
    KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT
    KAFKA_CONTROLLER_QUORUM_VOTERS: 1@kafka:9093
    KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
    KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
    KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
    KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS: 0
```
