package dev.jellystructure.media

import dev.jellystructure.config.AppConfig
import dev.jellystructure.config.PipelineStep

/**
 * Phase 265 (FR-265-5) — the steps a manual run executes, in the order it executes them: discovery first
 * (it runs whether or not it is listed), then the rest as configured. `runPipeline` orders its step plan
 * with [planOrder], and [pipelinePlan] answers what that order is, so Activity's chips and the run itself cannot
 * list different steps.
 */
fun planOrder(pipeline: List<PipelineStep>): List<PipelineStep> =
    listOf(pipeline.firstOrNull { it.step == "scan_files" } ?: PipelineStep(step = "scan_files")) +
        pipeline.filter { it.step != "scan_files" }

fun pipelinePlan(cfg: AppConfig): List<PipelineStep> = planOrder(effectivePipeline(cfg))
