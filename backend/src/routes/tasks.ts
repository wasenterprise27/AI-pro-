import crypto from 'node:crypto';
import { Router, type Response } from 'express';
import { z } from 'zod';
import type { AuthenticatedRequest } from '../middleware/auth.js';
import type { TaskStore, GeminiTaskRecord } from '../store/taskStore.js';
import { GeminiApiError, type GeminiService } from '../services/geminiService.js';
import { logger } from '../utils/logger.js';

const CreateBatchTaskSchema = z.object({
  prompt: z.string().trim().min(3).max(16_000),
  model: z.string().trim().min(3).max(80).default('gemini-2.5-flash'),
  systemInstruction: z.string().trim().max(4_000).optional(),
  displayName: z.string().trim().max(120).optional(),
});

const CreateVideoTaskSchema = z.object({
  prompt: z.string().trim().min(5).max(8_000),
  model: z.string().trim().min(3).max(80).default('veo-2.0-generate-001'),
  aspectRatio: z.enum(['9:16', '16:9', '1:1']).default('9:16'),
  durationSeconds: z.number().int().min(5).max(120).default(8),
});

const CreateInteractionTaskSchema = z.object({
  input: z.string().trim().min(3).max(16_000),
  model: z.string().trim().min(3).max(80).default('gemini-2.5-flash'),
  systemInstruction: z.string().trim().max(4_000).optional(),
});

const GenerateContentPackageSchema = z.object({
  topicOrUrl: z.string().trim().min(2).max(2_000),
  contentType: z.enum(['CAPTION', 'PRODUCT_DESC', 'BLOG', 'EMAIL', 'AD_COPY', 'STORY']),
  platform: z.string().trim().min(1).max(60),
  tone: z.string().trim().min(1).max(60),
  useBrandKit: z.boolean().optional().default(true),
  brandKit: z
    .object({
      brandName: z.string().max(120).optional(),
      tagline: z.string().max(240).optional(),
      voiceTone: z.string().max(120).optional(),
      targetAudience: z.string().max(240).optional(),
      ctaTemplate: z.string().max(400).optional(),
      defaultHashtags: z.string().max(400).optional(),
      brandKeywords: z.string().max(400).optional(),
      primaryFont: z.string().max(120).optional(),
    })
    .optional()
    .nullable(),
});

export interface TasksRouterDeps {
  taskStore: TaskStore;
  geminiService: GeminiService;
}

export function createTasksRouter(deps: TasksRouterDeps): Router {
  const router = Router();

  router.post('/api/gemini/content-package', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ error: 'UNAUTHORIZED', message: 'Authentication required.' });
      return;
    }

    const parsed = GenerateContentPackageSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        error: 'VALIDATION_ERROR',
        message: parsed.error.issues[0]?.message ?? 'Invalid content package request.',
        issues: parsed.error.issues,
      });
      return;
    }

    try {
      const pkg = await deps.geminiService.generateContentPackage(parsed.data);
      res.status(200).json({ ok: true, data: { package: pkg } });
    } catch (error) {
      handleTaskSubmissionError(error, res, `sync_${Date.now()}`, uid);
    }
  });

  router.post('/api/gemini/tasks/batch', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ error: 'UNAUTHORIZED', message: 'Authentication required.' });
      return;
    }

    const parsed = CreateBatchTaskSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        error: 'VALIDATION_ERROR',
        message: 'Invalid batch job request.',
        issues: parsed.error.issues,
      });
      return;
    }

    const taskId = `task_${crypto.randomUUID()}`;
    const now = Date.now();

    try {
      const submission = await deps.geminiService.submitBatchJob({
        taskId,
        userId: uid,
        model: parsed.data.model,
        prompt: parsed.data.prompt,
        systemInstruction: parsed.data.systemInstruction,
        displayName: parsed.data.displayName,
      });

      const record: GeminiTaskRecord = {
        taskId,
        userId: uid,
        taskType: 'BATCH',
        model: parsed.data.model,
        promptSummary: parsed.data.prompt.slice(0, 140),
        status: submission.status,
        externalResourceName: submission.externalResourceName,
        createdAtMs: now,
        updatedAtMs: now,
      };
      await deps.taskStore.createTask(record);

      res.status(202).json({
        task: record,
        webhookAttached: submission.webhookAttached,
      });
    } catch (error) {
      handleTaskSubmissionError(error, res, taskId, uid);
    }
  });

  router.post('/api/gemini/tasks/video', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ error: 'UNAUTHORIZED', message: 'Authentication required.' });
      return;
    }

    const parsed = CreateVideoTaskSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        error: 'VALIDATION_ERROR',
        message: 'Invalid video task request.',
        issues: parsed.error.issues,
      });
      return;
    }

    const taskId = `task_${crypto.randomUUID()}`;
    const now = Date.now();

    try {
      const submission = await deps.geminiService.submitVideoJob({
        taskId,
        userId: uid,
        model: parsed.data.model,
        prompt: parsed.data.prompt,
        aspectRatio: parsed.data.aspectRatio,
        durationSeconds: parsed.data.durationSeconds,
      });

      const record: GeminiTaskRecord = {
        taskId,
        userId: uid,
        taskType: 'VIDEO',
        model: parsed.data.model,
        promptSummary: parsed.data.prompt.slice(0, 140),
        status: submission.status,
        externalResourceName: submission.externalResourceName,
        createdAtMs: now,
        updatedAtMs: now,
      };
      await deps.taskStore.createTask(record);

      res.status(202).json({
        task: record,
        webhookAttached: submission.webhookAttached,
      });
    } catch (error) {
      handleTaskSubmissionError(error, res, taskId, uid);
    }
  });

  router.post('/api/gemini/tasks/interaction', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ error: 'UNAUTHORIZED', message: 'Authentication required.' });
      return;
    }

    const parsed = CreateInteractionTaskSchema.safeParse(req.body);
    if (!parsed.success) {
      res.status(400).json({
        error: 'VALIDATION_ERROR',
        message: 'Invalid interaction task request.',
        issues: parsed.error.issues,
      });
      return;
    }

    const taskId = `task_${crypto.randomUUID()}`;
    const now = Date.now();

    try {
      const submission = await deps.geminiService.submitInteractionJob({
        taskId,
        userId: uid,
        model: parsed.data.model,
        input: parsed.data.input,
        systemInstruction: parsed.data.systemInstruction,
      });

      const record: GeminiTaskRecord = {
        taskId,
        userId: uid,
        taskType: 'INTERACTION',
        model: parsed.data.model,
        promptSummary: parsed.data.input.slice(0, 140),
        status: submission.status,
        externalResourceName: submission.externalResourceName,
        createdAtMs: now,
        updatedAtMs: now,
      };
      await deps.taskStore.createTask(record);

      res.status(202).json({
        task: record,
        webhookAttached: submission.webhookAttached,
      });
    } catch (error) {
      handleTaskSubmissionError(error, res, taskId, uid);
    }
  });

  router.get('/api/gemini/tasks', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ error: 'UNAUTHORIZED', message: 'Authentication required.' });
      return;
    }

    const tasks = await deps.taskStore.listUserTasks(uid, 25);
    res.status(200).json({ tasks });
  });

  router.get('/api/gemini/tasks/:taskId', async (req: AuthenticatedRequest, res: Response) => {
    const uid = req.authUser?.uid;
    if (!uid) {
      res.status(401).json({ error: 'UNAUTHORIZED', message: 'Authentication required.' });
      return;
    }

    const taskId = String(req.params.taskId ?? '').trim();
    if (!taskId || taskId.length > 120) {
      res.status(400).json({ error: 'INVALID_TASK_ID', message: 'Invalid taskId parameter.' });
      return;
    }

    const task = await deps.taskStore.getTask(taskId);
    if (!task) {
      res.status(404).json({ error: 'NOT_FOUND', message: 'Task not found.' });
      return;
    }

    // Strict ownership enforcement
    if (task.userId !== uid) {
      res.status(403).json({ error: 'FORBIDDEN', message: 'Access denied for this task.' });
      return;
    }

    res.status(200).json({ task });
  });

  return router;
}

function handleTaskSubmissionError(
  error: unknown,
  res: Response,
  taskId: string,
  userId: string
): void {
  if (error instanceof GeminiApiError) {
    logger.warn('Gemini async task submission failed', {
      taskId,
      userId,
      statusCode: error.statusCode,
      message: error.message,
    });
    res.status(error.statusCode).json({
      error: 'GEMINI_API_ERROR',
      message: error.message,
    });
    return;
  }

  logger.error('Unexpected error creating async Gemini task', {
    taskId,
    userId,
    error: error instanceof Error ? error.message : 'Unknown error',
  });
  res.status(500).json({
    error: 'INTERNAL_ERROR',
    message: 'Failed to submit Gemini async task.',
  });
}
