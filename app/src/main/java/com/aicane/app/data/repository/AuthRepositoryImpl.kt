package com.aicane.app.data.repository

import com.aicane.app.data.local.OnboardingStore
import com.aicane.app.data.local.TokenStorage
import com.aicane.app.data.local.jwtSubject
import com.aicane.app.data.remote.api.AuthApi
import com.aicane.app.data.remote.dto.auth.GoogleLoginRequest
import com.aicane.app.data.remote.dto.auth.LoginRequest
import com.aicane.app.data.remote.dto.auth.ResendCodeRequest
import com.aicane.app.data.remote.dto.auth.SignupRequest
import com.aicane.app.data.remote.dto.auth.VerifyEmailRequest
import com.aicane.app.domain.repository.AuthRepository
import com.aicane.app.domain.repository.DestinationRepository
import com.aicane.app.domain.repository.GuardianRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 완료 표시가 없는 계정에 온보딩을 보여줄지. 서버 보호자·목적지 수로 판단한다.
 * 하나라도 있으면 기존 사용자(false). 둘 다 조회에 실패하면 기존 사용자로 본다(false).
 */
internal fun shouldShowOnboarding(guardianCount: Result<Int>, destinationCount: Result<Int>): Boolean {
    if (guardianCount.isFailure && destinationCount.isFailure) return false
    return (guardianCount.getOrNull() ?: 0) == 0 && (destinationCount.getOrNull() ?: 0) == 0
}

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val authApi: AuthApi,
    private val tokenStorage: TokenStorage,
    private val onboardingStore: OnboardingStore,
    private val guardianRepository: GuardianRepository,
    private val destinationRepository: DestinationRepository,
) : AuthRepository {

    override suspend fun signup(email: String, name: String, password: String): Result<Unit> =
        runCatching {
            authApi.signup(SignupRequest(email, name, password))
            tokenStorage.userName  = name
            tokenStorage.userEmail = email
        }

    override suspend fun resendCode(email: String): Result<Unit> =
        runCatching { authApi.resendCode(ResendCodeRequest(email)) }

    override suspend fun verifyEmail(email: String, code: String): Result<Unit> =
        runCatching { authApi.verifyEmail(VerifyEmailRequest(email, code)) }

    override suspend fun login(email: String, password: String): Result<Boolean> =
        runCatching {
            val response = authApi.login(LoginRequest(email, password))
            tokenStorage.accessToken  = response.accessToken
            tokenStorage.refreshToken = response.refreshToken
            tokenStorage.userId       = response.userId
            tokenStorage.userEmail    = email
            resolveIsFirst()
        }

    override suspend fun loginWithGoogle(idToken: String): Result<Boolean> =
        runCatching {
            val response = authApi.loginWithGoogle(GoogleLoginRequest(idToken))
            tokenStorage.accessToken  = response.accessToken
            tokenStorage.refreshToken = response.refreshToken
            tokenStorage.userId       = response.userId
            resolveIsFirst()
        }

    /**
     * 온보딩(지팡이 연결·보호자 등록)을 보여줄지 판단한다.
     * 1) 이 계정의 완료 표시가 있으면 아니다.
     * 2) 표시가 없으면(재설치·다른 폰) 서버에 보호자나 목적지가 하나라도 있으면 기존 사용자로 보고 표시를 남긴다.
     * 3) 서버 조회가 모두 실패하면 기존 사용자로 본다. 지팡이 연결은 목적지 화면에서도 할 수 있다.
     */
    private suspend fun resolveIsFirst(): Boolean {
        val userId = currentUserId()
        if (userId != null && onboardingStore.isDone(userId)) return false
        val guardianCount = guardianRepository.getGuardians().map { it.size }
        val destinationCount = destinationRepository.getDestinations().map { it.size }
        // 서버에 데이터가 확인된 경우에만 완료 표시를 남긴다. 조회 실패로 건너뛴 경우는 다음 로그인 때 다시 판단한다.
        val hasServerData = (guardianCount.getOrNull() ?: 0) > 0 || (destinationCount.getOrNull() ?: 0) > 0
        if (hasServerData) completeOnboarding()
        return shouldShowOnboarding(guardianCount, destinationCount)
    }

    override fun completeOnboarding() {
        currentUserId()?.let(onboardingStore::markDone)
    }

    override fun currentUserId(): String? = jwtSubject(tokenStorage.accessToken)

    override suspend fun logout(): Result<Unit> = runCatching {
        runCatching { authApi.logout() }
        tokenStorage.clearAll()
    }

    override fun getUserInfo(): Pair<String, String> =
        Pair(tokenStorage.userName ?: "", tokenStorage.userEmail ?: "")

    override suspend fun refreshUserInfo(): Result<Pair<String, String>> = runCatching {
        val me = authApi.getMe()
        tokenStorage.userId    = me.userId
        tokenStorage.userName  = me.nickname
        tokenStorage.userEmail = me.email
        Pair(me.nickname, me.email)
    }
}
