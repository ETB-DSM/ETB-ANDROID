package com.aicane.app.domain.validation

/**
 * 입력한 이메일이 로그인한 계정의 이메일인지. 서버와 같이 앞뒤 공백을 빼고 대소문자를 무시한다.
 * 빠른 안내용이며 최종 판단은 서버(GUARDIAN_EMAIL_IS_SELF)가 한다.
 */
fun isSelfEmail(input: String, accountEmail: String): Boolean {
    val account = accountEmail.trim()
    return account.isNotEmpty() && input.trim().equals(account, ignoreCase = true)
}
