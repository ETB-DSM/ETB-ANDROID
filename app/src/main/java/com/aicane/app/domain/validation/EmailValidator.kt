package com.aicane.app.domain.validation

/**
 * 이메일 형식 검사. android.util.Patterns는 JVM 단위 테스트에서 쓸 수 없어 순수 정규식을 쓴다.
 * 로컬 파트는 RFC 5322 atext(점은 연속 · 앞뒤 불가)를 허용해 서버(go-playground email)가 받는 주소를 막지 않는다.
 * 마지막 도메인 라벨은 2자 이상이며 punycode TLD(xn--…)도 허용한다.
 */
object EmailValidator {
    private const val ATEXT = "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+"
    private val EMAIL = Regex(
        "^$ATEXT(\\.$ATEXT)*@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z][A-Za-z0-9-]*[A-Za-z0-9]$"
    )

    fun isValid(email: String): Boolean = EMAIL.matches(email)
}
