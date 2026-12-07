"""시연용 민원을 backend API로 등록한다 (회원가입 → 로그인 → 민원 등록).

문장은 모두 직접 쓴 것이다. AI Hub 데이터의 문장은 이용 조건상 화면에 보여 줄 수 없어서 쓰지 않는다.
- 앞의 20건: 분야 분류 시연용 (분야마다 다른 내용, 실험 02 문서의 '시연 민원 20건')
- 뒤의 30건: 토픽·군집 분석 시연용 (같은 이슈를 여러 사람이 신고하는 상황을 가정해 이슈마다 4~6건)

같은 제목의 민원이 이미 있으면 건너뛴다. 그래서 여러 번 실행해도 중복으로 쌓이지 않는다.
등록할 때 backend가 하는 일(개인정보 가리기, 분야 분류)은 화면에서 등록할 때와 같다.

사용법 (backend·model-service를 띄운 뒤, 레포 폴더에서):
    python scripts/seed_demo.py --email demo@example.com --password <비밀번호> --name 시연용
    python scripts/seed_demo.py --base-url http://localhost:8080/api ...   # 주소가 다를 때
"""
import argparse
import json
import sys
import time
import urllib.error
import urllib.request

COMPLAINTS = [
    # ---- 분야 분류 시연용 20건 ----
    ("자동차 명의 이전 서류 문의", "중고차를 샀는데 명의 이전 등록을 하려면 구청에 어떤 서류를 가져가야 하는지 궁금합니다."),
    ("노인 일자리 사업 신청", "올해 일흔이 되신 아버지가 노인 일자리 사업에 참여하고 싶어 하시는데 신청은 어디서 하나요?"),
    ("전통시장 상품권 가맹점 등록", "전통시장에서 반찬 가게를 하는데 온누리상품권 가맹점으로 등록하는 방법을 알려주세요."),
    ("여권 재발급 준비물", "여권 유효기간이 6개월 남았는데 재발급을 받으려면 어떤 서류와 사진이 필요한가요?"),
    ("아동수당과 부모급여 신청", "아이가 태어났는데 아동수당과 부모급여를 한 번에 신청할 수 있는 방법이 있나요?"),
    ("사업자등록 업종 추가", "카페를 운영하다가 베이커리도 같이 하려고 하는데 사업자등록에 업종을 추가하는 절차가 궁금합니다."),
    ("가족관계증명서 대리 발급", "어머니 대신 가족관계증명서를 발급받으려면 위임장이 꼭 있어야 하나요?"),
    ("장애인 활동지원 시간 변경", "장애인 활동지원 서비스 시간을 늘리고 싶은데 다시 판정을 받아야 하는지 알고 싶습니다."),
    ("중소기업 수출 지원 사업 일정", "해외 판로를 넓히려고 하는데 중소기업 수출 지원 사업 신청 기간이 언제인지 알려주세요."),
    ("인감증명서 발급 시간", "주민센터에서 인감증명서를 발급받을 수 있는 시간과 필요한 신분증을 알려주세요."),
    ("독거노인 돌봄 서비스 신청", "혼자 사시는 할머니께 안부 확인과 도시락 배달 같은 돌봄 서비스를 신청하고 싶습니다."),
    ("청년 창업 공간 입주 모집", "청년 창업가를 위한 공유 오피스 입주 모집 공고가 언제 나오는지 알고 싶습니다."),
    ("전입신고 처리 기간", "이사하고 온라인으로 전입신고를 했는데 처리가 끝나기까지 며칠이 걸리는지 궁금합니다."),
    ("긴급 생계지원 문의", "갑자기 일자리를 잃어서 생활비가 부족합니다. 긴급 복지 생계지원을 받을 수 있을까요? 연락처는 010-2345-6789입니다."),
    ("소상공인 정책자금 대출 조건", "작은 식당을 열려고 하는데 소상공인 정책자금 대출을 받을 수 있는 조건과 금리를 알고 싶습니다."),
    ("주거급여 신청 방법", "월세를 내기가 어려운데 주거급여를 신청하면 얼마나 지원받을 수 있는지 알려주세요."),
    ("한부모 가정 양육비 지원", "한부모 가정인데 아이 양육비와 교육비를 지원받을 수 있는 제도가 있는지 궁금합니다."),
    ("소상공인 임대료 지원", "매출이 크게 줄어서 소상공인 임대료 지원 사업이 있는지 문의드립니다."),
    ("기초생활수급자 상담 요청", "소득이 거의 없는데 기초생활수급자로 생계급여를 받을 수 있는지 상담받고 싶어요."),
    ("주민등록등본 인터넷 발급", "주민센터에 가지 않고 인터넷으로 주민등록등본을 발급받을 수 있나요? 연락처 010-1234-5678로 안내 부탁드립니다."),
    # ---- 토픽·군집 분석 시연용 30건 (반복 이슈) ----
    # 여권 발급
    ("여권 발급 대기 시간이 너무 깁니다", "구청 여권 민원실에 대기 인원이 많아 두 시간 넘게 기다렸습니다. 여권 발급 예약제를 도입해 주세요."),
    ("여권 재발급 온라인 신청", "여권을 잃어버렸는데 재발급을 온라인으로 신청할 수 있는지, 구청에 꼭 가야 하는지 알고 싶습니다."),
    ("여권 수령 날짜 문의", "지난주에 여권을 신청했는데 언제쯤 수령할 수 있는지 알려주세요. 출국 날짜가 다가와서 걱정입니다."),
    ("긴급 여권 발급 가능 여부", "다음 주에 해외 출장이 잡혔는데 여권 유효기간이 지났습니다. 긴급 여권 발급이 가능한가요?"),
    ("여권 사진 규정", "여권 사진을 직접 찍어서 제출해도 되는지, 배경색과 크기 규정이 어떻게 되는지 알려주세요."),
    ("여권 민원실 토요일 운영 요청", "평일에는 회사 때문에 여권 민원실에 갈 수가 없습니다. 토요일에도 여권 발급 업무를 해 주세요."),
    # 증명서 발급 (무인민원발급기·정부24)
    ("무인민원발급기 고장", "주민센터 앞 무인민원발급기가 며칠째 고장이라 주민등록등본을 뗄 수가 없습니다. 빨리 고쳐 주세요."),
    ("무인민원발급기 설치 요청", "우리 동네 지하철역에 무인민원발급기를 설치해 주시면 증명서를 떼기가 훨씬 편할 것 같습니다."),
    ("정부24 증명서 출력 오류", "정부24에서 주민등록초본을 발급하려는데 출력 단계에서 계속 오류가 납니다. 해결 방법이 있을까요?"),
    ("증명서 발급 수수료", "무인민원발급기로 주민등록등본과 가족관계증명서를 발급할 때 수수료가 얼마인지 궁금합니다."),
    # 소상공인 지원금
    ("소상공인 지원금 지급일", "가게 매출이 줄어서 소상공인 지원금을 신청했는데 언제 지급되는지 알려주세요."),
    ("소상공인 지원금 신청 서류", "소상공인 지원금을 신청하려면 매출 감소를 증명하는 서류로 무엇을 내야 하나요?"),
    ("소상공인 대출 이자 지원", "소상공인 정책자금 대출 이자가 부담됩니다. 이자를 지원해 주는 제도가 있는지 알고 싶습니다."),
    ("소상공인 지원금 탈락 이유", "소상공인 지원금 신청이 탈락했다는 문자를 받았는데 어떤 기준으로 탈락했는지 확인하고 싶습니다."),
    ("소상공인 경영 컨설팅 신청", "가게 운영이 어려워 소상공인 경영 컨설팅 지원을 받고 싶습니다. 신청 방법을 알려주세요."),
    # 지역화폐·온누리상품권
    ("지역화폐 충전 한도", "이번 달 지역화폐 충전 한도가 줄었다고 들었는데 한 사람당 얼마까지 충전할 수 있나요?"),
    ("지역화폐 가맹점 확인", "지역화폐를 쓸 수 있는 가게인지 미리 확인하는 방법이 있을까요? 결제가 안 되는 가게가 많습니다."),
    ("지역화폐 할인율 유지 요청", "지역화폐 할인율이 낮아져서 아쉽습니다. 동네 상권을 위해 할인율을 유지해 주세요."),
    ("온누리상품권 구매처", "명절에 쓸 온누리상품권을 사려고 하는데 어느 은행에서 살 수 있는지 알려주세요."),
    ("지역화폐 앱 결제 오류", "지역화폐 앱으로 결제하려는데 오류가 나서 결제가 안 됩니다. 언제 고쳐지나요?"),
    # 기초연금
    ("기초연금 신청 자격", "어머니가 내년에 만 65세가 되시는데 기초연금을 받을 수 있는 소득 기준이 어떻게 되나요?"),
    ("기초연금 지급일", "기초연금이 매달 며칠에 들어오는지, 이번 달은 왜 늦게 들어왔는지 궁금합니다."),
    ("기초연금 감액 이유", "아버지 기초연금이 지난달부터 줄어서 들어왔습니다. 감액된 이유를 알고 싶습니다."),
    ("기초연금과 국민연금 함께 받기", "국민연금을 받고 있는데 기초연금도 함께 받을 수 있는지, 깎이는 금액은 얼마인지 알려주세요."),
    ("기초연금 대리 신청", "거동이 불편하신 할머니 대신 기초연금을 대리로 신청하려면 어떤 서류가 필요한가요?"),
    # 어린이집·아이돌봄
    ("어린이집 입소 대기", "아이를 국공립 어린이집에 보내려고 대기 신청을 했는데 순번이 언제 올지 알 수 있나요?"),
    ("아이돌봄 서비스 신청", "맞벌이라서 퇴근 전까지 아이를 돌봐 줄 아이돌봄 서비스를 신청하고 싶습니다. 비용 지원도 되나요?"),
    ("어린이집 보육료 지원", "어린이집 보육료 지원을 받고 있는데 다른 동네로 이사를 가면 다시 신청해야 하나요?"),
    ("아이돌봄 대기 기간", "아이돌봄 서비스를 신청한 지 두 달이 지났는데 아직 돌보미 연결이 안 됩니다."),
    ("시간제 보육 어린이집", "급할 때 몇 시간만 아이를 맡길 수 있는 시간제 보육 어린이집이 근처에 있는지 알려주세요."),
]


def call(base, method, path, body=None, token=None):
    data = None if body is None else json.dumps(body, ensure_ascii=False).encode("utf-8")
    headers = {"Content-Type": "application/json"} if data is not None else {}
    if token:
        headers["Authorization"] = "Bearer " + token
    request = urllib.request.Request(base + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=15) as response:
            return response.status, json.loads(response.read().decode("utf-8") or "null")
    except urllib.error.HTTPError as error:
        return error.code, json.loads(error.read().decode("utf-8") or "null")


def existing_titles(base, token):
    titles, page = set(), 0
    while True:
        status, body = call(base, "GET", f"/complaints?page={page}&size=100", token=token)
        if status != 200:
            raise SystemExit(f"민원 목록을 읽지 못했습니다 ({status}): {body}")
        titles.update(item["title"] for item in body["content"])
        page += 1
        if page >= body["totalPages"]:
            return titles


def main():
    parser = argparse.ArgumentParser(description="시연용 민원 등록")
    parser.add_argument("--base-url", default="http://localhost:8080/api")
    parser.add_argument("--email", required=True)
    parser.add_argument("--password", required=True)
    parser.add_argument("--name", default="시연용")
    args = parser.parse_args()
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    base = args.base_url.rstrip("/")

    status, _ = call(base, "POST", "/auth/signup", {"email": args.email, "password": args.password, "name": args.name})
    print("회원가입:", "새로 만듦" if status == 201 else "이미 있음" if status == 409 else status)
    status, body = call(base, "POST", "/auth/login", {"email": args.email, "password": args.password})
    if status != 200:
        raise SystemExit(f"로그인 실패 ({status}): {body}")
    token = body["accessToken"]

    have = existing_titles(base, token)
    todo = [(title, content) for title, content in COMPLAINTS if title not in have]
    print(f"시연 민원 {len(COMPLAINTS)}건 중 이미 있는 것 {len(COMPLAINTS) - len(todo)}건, 새로 등록 {len(todo)}건")
    for title, content in todo:
        status, body = call(base, "POST", "/complaints", {"title": title, "content": content}, token)
        if status != 201:
            raise SystemExit(f"등록 실패 ({status}): {title} {body}")
        print(f"  {body['id']:>4} {body['status']:<10} {str(body['category']):<4} {body['confidence']}  {title}")
        time.sleep(1.1)  # 등록 시각이 초 단위라, 목록에서 순서가 잘 보이게 간격을 둔다


if __name__ == "__main__":
    main()
