import { loadConfig } from '../config.js';
import { GeminiService } from '../services/geminiService.js';

const DEFAULT_EVENTS = [
  'batch.succeeded',
  'batch.failed',
  'batch.expired',
  'interaction.completed',
  'interaction.failed',
  'interaction.requires_action',
  'video.generated',
];

async function main() {
  const args = process.argv.slice(2);
  const command = args[0] ?? 'register';
  const config = loadConfig();
  const service = new GeminiService(config);

  if (!config.geminiApiKey) {
    console.error('Error: GEMINI_API_KEY must be set in environment to manage Gemini webhooks.');
    process.exit(1);
  }

  if (command === 'list') {
    const result = await service.listStaticWebhooks();
    console.log(JSON.stringify(result, null, 2));
    return;
  }

  if (command === 'delete') {
    const name = args[1];
    if (!name) {
      console.error('Usage: registerWebhook delete webhooks/<id>');
      process.exit(1);
    }
    const result = await service.deleteStaticWebhook(name);
    console.log(JSON.stringify(result, null, 2));
    return;
  }

  const webhookUrl = args[1] || service.getWebhookEndpointUrl();
  if (!webhookUrl) {
    console.error(
      'Error: Provide PUBLIC_BASE_URL in env or pass the full HTTPS webhook URL as an argument:\n' +
        '  PUBLIC_BASE_URL=https://<service>.a.run.app npm run webhook:register'
    );
    process.exit(1);
  }

  const result = await service.registerStaticWebhook({
    uri: webhookUrl,
    events: DEFAULT_EVENTS,
  });

  console.log('Webhook registered with Google Gemini WebhookService:');
  console.log(JSON.stringify(result, null, 2));
  console.log(
    '\nIMPORTANT: Copy the returned signingSecret (whsec_...) into Google Cloud Secret Manager as GEMINI_WEBHOOK_SECRET.'
  );
}

main().catch((err) => {
  console.error('Webhook registration command failed:', err instanceof Error ? err.message : err);
  process.exit(1);
});
