package com.pocket.dev.network

import com.pocket.dev.model.ProviderProtocol
import org.junit.Assert.assertEquals
import org.junit.Test

class FreeLlmApiClientTest {
    private val client = ProviderApiClient()

    @Test
    fun freeLlmApiBase_normalizesV1Suffix() {
        assertEquals("http://127.0.0.1:3001/v1", freeLlmApiBase("http://127.0.0.1:3001"))
        assertEquals("http://127.0.0.1:3001/v1", freeLlmApiBase("http://127.0.0.1:3001/v1"))
        assertEquals("http://127.0.0.1:3001/v1", freeLlmApiBase("http://127.0.0.1:3001/v1/"))
        assertEquals("https://llm.example.com/v1", freeLlmApiBase("https://llm.example.com"))
    }

    @Test
    fun modelDiscovery_onlyReadyModels() {
        val endpoints = client.modelEndpoints("http://127.0.0.1:3001/v1", ProviderProtocol.FREELLM_API)
        assertEquals(listOf("http://127.0.0.1:3001/v1/models?execution_status=ready"), endpoints)
    }

    @Test
    fun validation_usesAnthropicMessagesOnGateway() {
        assertEquals(
            "http://127.0.0.1:3001/v1/messages",
            client.messagesEndpoint("http://127.0.0.1:3001", ProviderProtocol.FREELLM_API),
        )
    }
}
