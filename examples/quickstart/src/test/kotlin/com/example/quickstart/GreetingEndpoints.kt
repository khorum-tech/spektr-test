package com.example.quickstart

import org.khorum.oss.spektr.dsl.EndpointModule
import org.khorum.oss.spektr.dsl.rest.RestEndpointRegistry

class GreetingEndpoints : EndpointModule {
    override fun RestEndpointRegistry.configure() {
        get("/api/hello/{name}") { request ->
            returnBody(mapOf("message" to "Hello, ${request.pathVariables["name"]}!"))
        }
    }
}
