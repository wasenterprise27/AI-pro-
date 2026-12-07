import type { Pool } from 'pg';
import type {
  GeminiTaskRecord,
  GeminiTaskStatus,
  TaskStore,
  WebhookApplyResult,
  WebhookEventUpdate,
} from './taskStore.js';

const TERMINAL_STATUSES = new Set<GeminiTaskStatus>(['SUCCEEDED', 'FAILED', 'EXPIRED']);

function resolveNextStatus(
  current: GeminiTaskStatus | undefined,
  incoming: GeminiTaskStatus
): GeminiTaskStatus {
  if (current && TERMINAL_STATUSES.has(current) && !TERMINAL_STATUSES.has(incoming)) {
    return current;
  }
  return incoming;
}

interface TaskRow {
  task_id: string;
  user_uid: string;
  task_type: string;
  model: string;
  prompt_summary: string;
  status: string;
  external_resource_name: string | null;
  output_uri: string | null;
  result_summary: string | null;
  result_payload: Record<string, unknown> | null;
  error_message: string | null;
  last_webhook_id: string | null;
  last_event_type: string | null;
  created_at_ms: string | number;
  updated_at_ms: string | number;
}

function mapRow(row: TaskRow): GeminiTaskRecord {
  return {
    taskId: row.task_id,
    userId: row.user_uid,
    taskType: row.task_type as GeminiTaskRecord['taskType'],
    model: row.model,
    promptSummary: row.prompt_summary,
    status: row.status as GeminiTaskStatus,
    externalResourceName: row.external_resource_name ?? undefined,
    outputUri: row.output_uri ?? undefined,
    resultSummary: row.result_summary ?? undefined,
    resultPayload: row.result_payload ?? undefined,
    errorMessage: row.error_message ?? undefined,
    lastWebhookId: row.last_webhook_id ?? undefined,
    lastEventType: row.last_event_type ?? undefined,
    createdAtMs: Number(row.created_at_ms),
    updatedAtMs: Number(row.updated_at_ms),
  };
}

export class PostgresTaskStore implements TaskStore {
  private readonly pool: Pool;

  constructor(pool: Pool) {
    this.pool = pool;
  }

  public async createTask(task: GeminiTaskRecord): Promise<GeminiTaskRecord> {
    const res = await this.pool.query<TaskRow>(
      `INSERT INTO gemini_async_tasks (
        task_id, user_uid, task_type, model, prompt_summary, status,
        external_resource_name, output_uri, result_summary, result_payload,
        error_message, last_webhook_id, last_event_type, created_at_ms, updated_at_ms
      ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10::jsonb,$11,$12,$13,$14,$15)
      ON CONFLICT (task_id) DO UPDATE SET
        status = EXCLUDED.status,
        external_resource_name = COALESCE(EXCLUDED.external_resource_name, gemini_async_tasks.external_resource_name),
        updated_at_ms = EXCLUDED.updated_at_ms
      RETURNING *`,
      [
        task.taskId,
        task.userId,
        task.taskType,
        task.model,
        task.promptSummary,
        task.status,
        task.externalResourceName ?? null,
        task.outputUri ?? null,
        task.resultSummary ?? null,
        task.resultPayload ? JSON.stringify(task.resultPayload) : null,
        task.errorMessage ?? null,
        task.lastWebhookId ?? null,
        task.lastEventType ?? null,
        task.createdAtMs,
        task.updatedAtMs,
      ]
    );
    return mapRow(res.rows[0]!);
  }

  public async getTask(taskId: string): Promise<GeminiTaskRecord | null> {
    const res = await this.pool.query<TaskRow>(
      'SELECT * FROM gemini_async_tasks WHERE task_id = $1 LIMIT 1',
      [taskId]
    );
    return res.rows[0] ? mapRow(res.rows[0]) : null;
  }

  public async listUserTasks(userId: string, limit = 25): Promise<GeminiTaskRecord[]> {
    const safeLimit = Math.max(1, Math.min(100, limit));
    const res = await this.pool.query<TaskRow>(
      'SELECT * FROM gemini_async_tasks WHERE user_uid = $1 ORDER BY updated_at_ms DESC LIMIT $2',
      [userId, safeLimit]
    );
    return res.rows.map(mapRow);
  }

  public async updateTask(
    taskId: string,
    patch: Partial<GeminiTaskRecord>
  ): Promise<GeminiTaskRecord | null> {
    const existing = await this.getTask(taskId);
    if (!existing) return null;

    const merged: GeminiTaskRecord = {
      ...existing,
      ...patch,
      updatedAtMs: Date.now(),
    };

    const res = await this.pool.query<TaskRow>(
      `UPDATE gemini_async_tasks SET
        status = $2,
        external_resource_name = $3,
        output_uri = $4,
        result_summary = $5,
        result_payload = $6::jsonb,
        error_message = $7,
        last_webhook_id = $8,
        last_event_type = $9,
        updated_at_ms = $10
      WHERE task_id = $1
      RETURNING *`,
      [
        taskId,
        merged.status,
        merged.externalResourceName ?? null,
        merged.outputUri ?? null,
        merged.resultSummary ?? null,
        merged.resultPayload ? JSON.stringify(merged.resultPayload) : null,
        merged.errorMessage ?? null,
        merged.lastWebhookId ?? null,
        merged.lastEventType ?? null,
        merged.updatedAtMs,
      ]
    );
    return res.rows[0] ? mapRow(res.rows[0]) : null;
  }

  public async claimWebhookAndApplyUpdate(
    update: WebhookEventUpdate
  ): Promise<WebhookApplyResult> {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');

      const existingWebhook = await client.query<{ task_id: string | null }>(
        'SELECT task_id FROM processed_webhooks WHERE webhook_id = $1 FOR UPDATE',
        [update.webhookId]
      );

      if (existingWebhook.rows.length > 0) {
        const linkedTaskId = existingWebhook.rows[0]!.task_id ?? update.taskIdHint;
        let matchedTask: GeminiTaskRecord | null = null;
        if (linkedTaskId) {
          const tRes = await client.query<TaskRow>(
            'SELECT * FROM gemini_async_tasks WHERE task_id = $1 LIMIT 1',
            [linkedTaskId]
          );
          if (tRes.rows[0]) matchedTask = mapRow(tRes.rows[0]);
        }
        await client.query('COMMIT');
        return { duplicate: true, matchedTask };
      }

      let taskRow: TaskRow | undefined;
      if (update.taskIdHint) {
        const tRes = await client.query<TaskRow>(
          'SELECT * FROM gemini_async_tasks WHERE task_id = $1 FOR UPDATE',
          [update.taskIdHint]
        );
        taskRow = tRes.rows[0];
      } else if (update.externalResourceName) {
        const tRes = await client.query<TaskRow>(
          'SELECT * FROM gemini_async_tasks WHERE external_resource_name = $1 LIMIT 1 FOR UPDATE',
          [update.externalResourceName]
        );
        taskRow = tRes.rows[0];
      }

      const now = Date.now();
      let matchedTask: GeminiTaskRecord | null = null;

      if (taskRow) {
        const current = mapRow(taskRow);
        const nextStatus = resolveNextStatus(current.status, update.nextStatus);
        const updatedRes = await client.query<TaskRow>(
          `UPDATE gemini_async_tasks SET
            status = $2,
            external_resource_name = $3,
            output_uri = $4,
            result_summary = $5,
            result_payload = $6::jsonb,
            error_message = $7,
            last_webhook_id = $8,
            last_event_type = $9,
            updated_at_ms = $10
          WHERE task_id = $1
          RETURNING *`,
          [
            current.taskId,
            nextStatus,
            update.externalResourceName ?? current.externalResourceName ?? null,
            update.outputUri ?? current.outputUri ?? null,
            update.resultSummary ?? current.resultSummary ?? null,
            update.resultPayload
              ? JSON.stringify(update.resultPayload)
              : current.resultPayload
                ? JSON.stringify(current.resultPayload)
                : null,
            update.errorMessage ?? current.errorMessage ?? null,
            update.webhookId,
            update.eventType,
            now,
          ]
        );
        matchedTask = updatedRes.rows[0] ? mapRow(updatedRes.rows[0]) : null;
      }

      await client.query(
        `INSERT INTO processed_webhooks (
          webhook_id, event_type, verification_method, task_id,
          external_resource_name, received_at_ms, expires_at_ms
        ) VALUES ($1,$2,$3,$4,$5,$6,$7)`,
        [
          update.webhookId,
          update.eventType,
          update.verificationMethod,
          matchedTask?.taskId ?? update.taskIdHint ?? null,
          update.externalResourceName ?? null,
          now,
          now + 7 * 24 * 60 * 60 * 1000,
        ]
      );

      await client.query('COMMIT');
      return { duplicate: false, matchedTask };
    } catch (error) {
      await client.query('ROLLBACK');
      throw error;
    } finally {
      client.release();
    }
  }
}
