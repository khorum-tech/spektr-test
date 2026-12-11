package org.khorum.oss.spektr.test.fixtures.endpoints

import org.khorum.oss.spektr.dsl.EndpointModule
import org.khorum.oss.spektr.test.fixtures.endpoints.helpers.EndpointHelper

/** Endpoint modules used as fixtures by the tests. Their package holds nothing else. */
class TestEndpoints : EndpointModule {
    val helper = EndpointHelper()
}

class OtherTestEndpoints : EndpointModule
