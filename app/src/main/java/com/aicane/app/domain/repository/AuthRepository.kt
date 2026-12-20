package com.aicane.app.domain.repository

interface AuthRepository {
    suspend fun signup(email: String, name: String, password: String): Result<Unit>
    suspend fun resendCode(email: String): Result<Unit>
    suspend fun verifyEmail(email: String, code: String): Result<Unit>
    suspend fun login(email: String, password: String): Result<Boolean>
    suspend fun loginWithGoogle(idToken: String): Result<Boolean>
    suspend fun logout(): Result<Unit>
    fun getUserInfo(): Pair<String, String>  // (name, email)
    /** 서버(GET /users/me)에서 받아 로컬에 저장한 뒤 (name, email) 반환 */
    suspend fun refreshUserInfo(): Result<Pair<String, String>>
    /** 현재 계정의 온보딩 완료 표시 */
    fun completeOnboarding()
    /** 로그인한 계정의 사용자 ID(JWT sub). 로그아웃 상태면 null */
    fun currentUserId(): String?
}
