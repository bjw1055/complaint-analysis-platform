package com.complaintplatform.complaint.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PersonalInfoMaskerTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
            "010-1234-5678|010-****-****",
            "01012345678|010********",
            "'010 1234 5678'|'010 **** ****'",
            "010.1234.5678|010.****.****",
            "011-123-4567|011-***-****",
            "02-123-4567|02-***-****",
            "0212345678|02********",
            "031-1234-5678|031-****-****",
            "070-1234-5678|070-****-****",
            "900101-1234567|900101-*******",
            "9001011234567|900101*******",
            "'900101 1234567'|'900101 *******'",
            "000229-4234567|000229-*******",
            "901231-5234567|901231-*******",
            "'제 번호는 010-1234-5678입니다.'|'제 번호는 010-****-****입니다.'",
            "'연락처(010-1234-5678)로 연락 주세요'|'연락처(010-****-****)로 연락 주세요'",
            "'집 02-123-4567, 휴대폰 010-9876-5432'|'집 02-***-****, 휴대폰 010-****-****'"
    })
    void 전화번호와_주민등록번호의_숫자를_가린다(String input, String expected) {
        assertThat(PersonalInfoMasker.mask(input)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "2026-12-03", "2026.12.03", "1,000,000원", "120다산콜", "1588-1234", "02-120",
            "4010-1234-5678-9012", "010-****-5678", "버스 101번", "3.14", "123-456-789012",
            "1234567890123", "주소 서울시 중구 세종대로 110"
    })
    void 전화번호나_주민등록번호가_아닌_숫자는_그대로_둔다(String input) {
        assertThat(PersonalInfoMasker.mask(input)).isEqualTo(input);
    }

    @Test
    void 가려도_글자_수가_바뀌지_않는다() {
        String text = "연락처 010-1234-5678, 주민번호 900101-1234567";

        assertThat(PersonalInfoMasker.mask(text)).hasSameSizeAs(text);
    }

    @Test
    void null과_빈_문자열은_그대로_돌려준다() {
        assertThat(PersonalInfoMasker.mask(null)).isNull();
        assertThat(PersonalInfoMasker.mask("")).isEmpty();
    }
}
