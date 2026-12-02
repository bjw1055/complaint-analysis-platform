package com.complaintplatform.complaint.domain;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 민원 글의 전화번호와 주민등록번호(외국인등록번호 포함)를 저장하기 전에 가린다.
 *
 * <p>모델 전처리가 아니라 저장 규칙이라 model-service가 아닌 여기(complaint 모듈)에 둔다.
 * model-service가 꺼져 있어도 가려야 하기 때문이다.
 *
 * <p>숫자만 '*'로 바꾸고 구분 기호(-, ., 공백)는 그대로 두므로 글자 수가 바뀌지 않는다.
 * 앞뒤가 숫자나 '-'로 이어지면 더 긴 번호(카드번호, 날짜 등)의 일부로 보고 건드리지 않는다.
 * <ul>
 *   <li>휴대전화 010·011·016~019: 앞 3자리만 남긴다 (010-1234-5678 → 010-****-****)</li>
 *   <li>지역번호 전화 02, 031~064와 인터넷전화 070: 지역번호만 남긴다 (02-123-4567 → 02-***-****)</li>
 *   <li>주민·외국인등록번호: 생년월일 6자리만 남긴다 (900101-1234567 → 900101-*******)</li>
 * </ul>
 */
public final class PersonalInfoMasker {

    private static final String NOT_AFTER_NUMBER = "(?<![0-9-])";
    private static final String NOT_BEFORE_NUMBER = "(?![0-9-])";
    private static final String SEPARATOR = "[-. ]?";

    // 그룹 1은 남길 앞부분, 그룹 2는 숫자를 가릴 뒷부분(구분 기호 포함)이다.
    private static final Pattern RESIDENT_NUMBER = Pattern.compile(NOT_AFTER_NUMBER
            + "(\\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\\d|3[01]))(" + SEPARATOR + "[1-8]\\d{6})"
            + NOT_BEFORE_NUMBER);
    private static final Pattern MOBILE_PHONE = Pattern.compile(NOT_AFTER_NUMBER
            + "(01[016-9])(" + SEPARATOR + "\\d{3,4}" + SEPARATOR + "\\d{4})"
            + NOT_BEFORE_NUMBER);
    private static final Pattern AREA_PHONE = Pattern.compile(NOT_AFTER_NUMBER
            + "(0(?:2|3[1-3]|4[1-4]|5[1-5]|6[1-4]|70))(" + SEPARATOR + "\\d{3,4}" + SEPARATOR + "\\d{4})"
            + NOT_BEFORE_NUMBER);

    private PersonalInfoMasker() {
    }

    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String masked = maskDigits(RESIDENT_NUMBER, text);
        masked = maskDigits(MOBILE_PHONE, masked);
        return maskDigits(AREA_PHONE, masked);
    }

    private static String maskDigits(Pattern pattern, String text) {
        return pattern.matcher(text).replaceAll(match -> Matcher.quoteReplacement(
                match.group(1) + match.group(2).replaceAll("\\d", "*")));
    }
}
