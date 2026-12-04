package dev.daloni.aqw.datasource.remote

import dev.daloni.aqw.model.AgentId
import dev.daloni.aqw.snapshot.SinkCoordinates

class RemoteConfig(val coordinates: SinkCoordinates, val kid: String? = null) {
    companion object {
        val CREDENTIAL_ID = AgentId("aqw-remote")
    }
}
