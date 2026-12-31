package dev.jellystructure.server.routes

import dev.jellystructure.media.ExtrasApplyRequest
import dev.jellystructure.media.ExtrasArrangeService
import dev.jellystructure.ops.GateClass
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The files the operator chose *Leave it* for. */
@Serializable
data class ExtrasDismissRequest(val paths: List<String> = emptyList())

/** A History entry's id: the `moved_into_extras` line *Check again* and *Undo* act on. */
@Serializable
data class ExtrasHistoryRequest(@SerialName("history_id") val historyId: Long = 0L)

/**
 * DEB-11529 (a-title-shows-its-extras FR-11–FR-13) — Arrange extras. `GET` is the last finding; `POST /scan` rebuilds it in the background
 * (the Library run does too); `POST /proposal` says, for one title's rows as the overview has them, where each file would go and which
 * would not move; `POST /apply` is the operator's press for one title, run in the background; `POST /dismiss` is *Leave it*;
 * `POST /check` is *Check again* and `POST /undo` puts a title's files back. Nothing here moves a file without a press.
 */
fun Route.extrasArrangeRoutes(service: ExtrasArrangeService, scope: CoroutineScope) {
    route("/extras-arrange") {
        get {
            val r = service.last()
            if (r == null) call.respond(HttpStatusCode.NoContent) else call.respond(r)
        }
        post("/scan") {
            if (!service.beginScan()) { call.respond(HttpStatusCode.Conflict, mapOf("error" to "A scan or a move is already running")); return@post }
            scope.launch(GateClass.BACKGROUND) { service.scan() }
            call.respond(HttpStatusCode.Accepted, mapOf("ok" to true))
        }
        post("/proposal") {
            val req = runCatching { call.receive<ExtrasApplyRequest>() }.getOrNull()
            if (req == null || req.key.isBlank()) { call.respond(HttpStatusCode.BadRequest, mapOf("error" to "key is required")); return@post }
            call.respond(service.proposal(req))
        }
        post("/apply") {
            val req = runCatching { call.receive<ExtrasApplyRequest>() }.getOrNull()
            if (req == null || req.key.isBlank()) { call.respond(HttpStatusCode.BadRequest, mapOf("error" to "key is required")); return@post }
            val p = service.proposal(req)
            if (!p.canApply) { call.respond(HttpStatusCode.Conflict, p); return@post }
            if (!service.beginApply()) { call.respond(HttpStatusCode.Conflict, mapOf("error" to "A scan or a move is already running")); return@post }
            scope.launch(GateClass.BACKGROUND) { service.apply(req) }
            call.respond(HttpStatusCode.Accepted, mapOf("ok" to true))
        }
        post("/dismiss") {
            val req = runCatching { call.receive<ExtrasDismissRequest>() }.getOrDefault(ExtrasDismissRequest())
            if (req.paths.isEmpty()) { call.respond(HttpStatusCode.BadRequest, mapOf("error" to "paths is required")); return@post }
            call.respond(mapOf("dismissed" to service.dismiss(req.paths)))
        }
        post("/check") {
            val req = runCatching { call.receive<ExtrasHistoryRequest>() }.getOrDefault(ExtrasHistoryRequest())
            val r = service.checkAgain(req.historyId)
            if (r == null) call.respond(HttpStatusCode.NotFound, mapOf("error" to "No such move")) else call.respond(mapOf("state" to r.state, "steps" to r.steps, "error" to r.error))
        }
        post("/undo") {
            val req = runCatching { call.receive<ExtrasHistoryRequest>() }.getOrDefault(ExtrasHistoryRequest())
            val r = service.undo(req.historyId)
            if (r == null) call.respond(HttpStatusCode.NotFound, mapOf("error" to "No such move"))
            else call.respond(if (r.state == "failed") HttpStatusCode.Conflict else HttpStatusCode.OK, mapOf("state" to r.state, "steps" to r.steps, "error" to r.error))
        }
    }
}
