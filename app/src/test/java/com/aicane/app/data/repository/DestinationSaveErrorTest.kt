package com.aicane.app.data.repository

import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class DestinationSaveErrorTest {
    private fun http(code: Int) =
        HttpException(Response.error<Any>(code, """{"message":"x","errorCode":"Y"}""".toResponseBody()))

    @Test fun badRequest() = assertTrue(saveErrorMessage(http(400)).endsWith("(400)"))
    @Test fun unauthorized() = assertTrue(saveErrorMessage(http(401)).contains("로그인"))
    @Test fun serverError() = assertTrue(saveErrorMessage(http(502)).contains("서버 오류"))
    @Test fun otherHttp() = assertTrue(saveErrorMessage(http(409)).endsWith("(409)"))
    @Test fun network() = assertEquals("네트워크 연결을 확인해 주세요.", saveErrorMessage(IOException()))
    @Test fun unknown() = assertEquals("목적지 저장에 실패했습니다.", saveErrorMessage(RuntimeException()))
}
