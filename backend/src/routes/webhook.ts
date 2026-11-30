import { Router, type Request, type Response } from 'express';
import { z } from 'zod';
import {
  GeminiWebhookVerifier,
  WebhookVerificationError,
} from '../security/webhookVerifier.js';
import type { GeminiTaskStatus, TaskStore } from '../store/taskStore.js';
import type { GeminiService } from '../services/geminiService.js';
import { logger } from '../utils/logger.js';

const WebhookEnvelopeSchema = z
  .object({
    type: z.string().min(1).optional(),
    eventType: z.string().min(1).optional(),
    event_type: z.string().min(1).optional(),
    version: z.string().optional(),
    timestamp: z.string().optional(),
    data: z.record(z.string(), z.unknown()).optional(),
    metadata: z.record(z.string(), z.unknown()).optional(),
    user_metadata: z.record(z.string(), z.unknown()).optional(),
    userMetadata: z.record(z.string(), z.unknown()).optional(),
    state: z.string().optional(),
    status: z.string().optional(),
    error: z.unknown().optional(),
  })
  .passthrough();

export interface WebhookRouterDeps {
  verifier: GeminiWebhookVerifier;
  taskStore: TaskStore;
  geminiService?: GeminiService;
}

function asRecord(val: unknown): Record<string, unknown> | undefined {
  return val && typeof val === 'object' && !Array.isArray(val)
    ? (val as Record<string, unknown>)
    : undefined;
}

function pickFirstString(...candidates: unknown[]): string | undefined {
  for (const candidate of candidates) {
    if (typeof candidate === 'string' && candidate.trim().length > 0) {
      return candidate.trim();
    }
  }
  return undefined;
}

function classifyGeminiEvent(
  eventType: string,
  data: Record<string, unknown>
): { nextStatus: GeminiTaskStatus; errorMessage?: string } {
  const normalizedType = eventType.toLowerCase();
  const batchObj = asRecord(data.batch);
  const interactionObj = asRecord(data.interaction);
  const operationObj = asRecord(data.operation);

  const rawState =
    pickFirstString(
      data.state,
      data.status,
      batchObj?.state,
      interactionObj?.status,
      operationObj?.state
    )?.toUpperCase() ?? '';

  const errorObj = asRecord(data.error) ?? asRecord(batchObj?.error) ?? asRecord(operationObj?.error);
  const errorMsg =
    pickFirstString(errorObj?.message, typeof data.error === 'string' ? data.error : undefined) ??
    undefined;

  if (
    normalizedType === 'batch.expired' ||
    rawState === 'EXPIRED' ||
    rawState === 'JOB_STATE_EXPIRED'
  ) {
    return {
      nextStatus: 'EXPIRED',
      errorMessage: errorMsg ?? 'Gemini batch job expired before completion.',
    };
  }

  if (
    normalizedType === 'batch.failed' ||
    normalizedType === 'interaction.failed' ||
    normalizedType.endsWith('.failed') ||
    rawState.includes('FAILED') ||
    rawState.includes('CANCELLED') ||
    Boolean(errorObj && !normalizedType.endsWith('succeeded') && !normalizedType.endsWith('completed'))
  ) {
    return {
      nextStatus: 'FAILED',
      errorMessage: errorMsg ?? `Gemini task failed (${eventType}).`,
    };
  }

  if (
    normalizedType === 'batch.succeeded' ||
    normalizedType === 'interaction.completed' ||
    normalizedType === 'video.generated' ||
    normalizedType.endsWith('.succeeded') ||
    normalizedType.endsWith('.completed') ||
    rawState === 'SUCCEEDED' ||
    rawState === 'JOB_STATE_SUCCEEDED' ||
    rawState === 'COMPLETED' ||
    operationObj?.done === true
  ) {
    return { nextStatus: 'SUCCEEDED' };
  }

  if (
    normalizedType === 'interaction.requires_action' ||
    rawState === 'REQUIRES_ACTION'
  ) {
    return { nextStatus: 'REQUIRES_ACTION' };
  }

  if (
    rawState.includes('RUNNING') ||
    rawState.includes('IN_PROGRESS') ||
    normalizedType.includes('running') ||
    normalizedType.includes('progress')
  ) {
    return { nextStatus: 'IN_PROGRESS' };
  }

  return { nextStatus: 'PENDING' };
}

function extractInlineSummary(data: Record<string, unknown>): {
  outputUri?: string;
  resultSummary?: string;
  resultPayload?: Record<string, unknown>;
} {
  const batchObj = asRecord(data.batch);
  const interactionObj = asRecord(data.interaction);
  const operationObj = asRecord(data.operation);
  const outputObj = asRecord(data.output) ?? asRecord(batchObj?.dest) ?? asRecord(batchObj?.output);
  const responseObj = asRecord(operationObj?.response) ?? asRecord(data.response);

  const outputUri = pickFirstString(
    data.outputUri,
    data.output_uri,
    outputObj?.fileName,
    outputObj?.responsesFile,
    outputObj?.uri,
    asRecord(responseObj?.generatedVideos)?.uri
  );

  let resultSummary = pickFirstString(
    data.resultSummary,
    data.summary,
    interactionObj?.status ? `Interaction status: ${interactionObj.status}` : undefined
  );

  if (!resultSummary && outputUri) {
    resultSummary = `Output ready at ${outputUri}`;
  }

  const resultPayload = responseObj ?? outputObj ?? interactionObj;

  return {
    outputUri,
    resultSummary,
    resultPayload,
  };
}

export function createWebhookRouter(deps: WebhookRouterDeps): Router {
  const router = Router();

  router.post('/', async (req: Request, res: Response) => {
    const rawBody = Buffer.isBuffer(req.body)
      ? req.body
      : Buffer.from(typeof req.body === 'string' ? req.body : JSON.stringify(req.body ?? {}), 'utf8');

    const webhookId = req.header('webhook-id');
    const webhookTimestamp = req.header('webhook-timestamp');
    const webhookSignature = req.header('webhook-signature');

    try {
      const verification = await deps.verifier.verify(
        {
          webhookId,
          webhookTimestamp,
          webhookSignature,
        },
        rawBody
      );

      let parsedJson: unknown;
      try {
        parsedJson = JSON.parse(rawBody.toString('utf8'));
      } catch {
        res.status(400).json({
          error: 'INVALID_JSON',
          message: 'Webhook request body must be valid JSON.',
        });
        return;
      }

      const envelopeResult = WebhookEnvelopeSchema.safeParse(parsedJson);
      if (!envelopeResult.success) {
        res.status(400).json({
          error: 'INVALID_PAYLOAD',
          message: 'Webhook JSON payload failed structural validation.',
        });
        return;
      }

      const envelope = envelopeResult.data;
      const eventType =
        pickFirstString(envelope.type, envelope.eventType, envelope.event_type) ??
        (envelope.state ? `state.${envelope.state.toLowerCase()}` : 'unknown');

      const dataObj = asRecord(envelope.data) ?? (envelope as Record<string, unknown>);
      const batchObj = asRecord(dataObj.batch);
      const interactionObj = asRecord(dataObj.interaction);
      const operationObj = asRecord(dataObj.operation);
      const userMetadata =
        asRecord(dataObj.user_metadata) ??
        asRecord(dataObj.userMetadata) ??
        asRecord(batchObj?.user_metadata) ??
        asRecord(batchObj?.userMetadata) ??
        asRecord(envelope.user_metadata) ??
        asRecord(envelope.userMetadata);

      const taskIdHint = pickFirstString(userMetadata?.taskId, dataObj.taskId);
      const externalResourceName = pickFirstString(
        dataObj.name,
        batchObj?.name,
        operationObj?.name,
        interactionObj?.name,
        typeof interactionObj?.id === 'string' ? `interactions/${interactionObj.id}` : undefined,
        typeof dataObj.id === 'string' ? dataObj.id : undefined
      );

      const { nextStatus, errorMessage } = classifyGeminiEvent(eventType, dataObj);
      const extracted = extractInlineSummary(dataObj);

      const applyResult = await deps.taskStore.claimWebhookAndApplyUpdate({
        webhookId: verification.webhookId,
        eventType,
        verificationMethod: verification.method,
        taskIdHint,
        externalResourceName,
        nextStatus,
        outputUri: extracted.outputUri,
        resultSummary:
          extracted.resultSummary ??
          (nextStatus === 'SUCCEEDED'
            ? `Gemini event ${eventType} completed successfully.`
            : nextStatus === 'REQUIRES_ACTION'
              ? `Gemini interaction requires action.`
              : nextStatus === 'PENDING' || nextStatus === 'IN_PROGRESS'
                ? `Gemini task status updated: ${nextStatus}`
                : undefined),
        resultPayload: extracted.resultPayload,
        errorMessage,
      });

      if (applyResult.duplicate) {
        logger.info('Duplicate Gemini webhook ignored safely', {
          webhookId: verification.webhookId,
          eventType,
          taskId: applyResult.matchedTask?.taskId ?? taskIdHint ?? null,
        });
        res.status(200).json({
          received: true,
          duplicate: true,
          webhookId: verification.webhookId,
          eventType,
          taskId: applyResult.matchedTask?.taskId ?? null,
        });
        return;
      }

      logger.info('Processed verified Gemini webhook event', {
        webhookId: verification.webhookId,
        method: verification.method,
        eventType,
        nextStatus,
        taskId: applyResult.matchedTask?.taskId ?? taskIdHint ?? null,
        externalResourceName: externalResourceName ?? null,
      });

      // Optionally hydrate thin completed webhook notifications asynchronously without delaying 200 ACK
      if (
        nextStatus === 'SUCCEEDED' &&
        !extracted.resultPayload &&
        externalResourceName &&
        applyResult.matchedTask &&
        deps.geminiService
      ) {
        const matchedTaskId = applyResult.matchedTask.taskId;
        void deps.geminiService
          .fetchResource(externalResourceName)
          .then(async (resourceDetails) => {
            await deps.taskStore.updateTask(matchedTaskId, {
              resultPayload: resourceDetails,
              resultSummary: `Hydrated result from ${externalResourceName}`,
            });
          })
          .catch((err) => {
            logger.warn('Non-fatal async resource hydration failed after webhook ACK', {
              taskId: matchedTaskId,
              externalResourceName,
              error: err instanceof Error ? err.message : 'Unknown error',
            });
          });
      }

      res.status(200).json({
        received: true,
        duplicate: false,
        webhookId: verification.webhookId,
        eventType,
        status: nextStatus,
        taskId: applyResult.matchedTask?.taskId ?? null,
      });
    } catch (error) {
      if (error instanceof WebhookVerificationError) {
        logger.warn('Rejected unverified Gemini webhook', {
          code: error.code,
          statusCode: error.statusCode,
          webhookId: webhookId ?? null,
        });
        res.status(error.statusCode).json({
          error: error.code,
          message: error.message,
        });
        return;
      }

      logger.error('Failed processing Gemini webhook event', {
        webhookId: webhookId ?? null,
        error: error instanceof Error ? error.message : 'Internal error',
      });
      // Return 500 so Gemini retries delivery with exponential backoff
      res.status(500).json({
        error: 'WEBHOOK_PROCESSING_ERROR',
        message: 'Temporary error processing webhook notification.',
      });
    }
  });

  return router;
}
