import { DatabaseSync } from 'node:sqlite';
import cors from 'cors';
import express from 'express';
import { AppConfig } from './config.js';
import { createAdminRouter } from './routes/admin.js';
import { createAuthRouter } from './routes/auth.js';
import { createPayoutsRouter } from './routes/payouts.js';
import { createUserRouter } from './routes/user.js';
import { createWebhooksRouter } from './routes/webhooks.js';
import { FetchLike } from './services/ifscService.js';

export function createApp(
  db: DatabaseSync,
  config: AppConfig,
  fetchFn: FetchLike = fetch,
) {
  const app = express();
  app.use(cors());
  app.use(express.json());

  app.get('/api/health', (_req, res) => {
    res.json({
      status: 'ok',
      service: 'datavault-pro-backend',
      gatewayMode: config.payoutGatewayMode,
      realtimeSse: true,
      timestamp: new Date().toISOString(),
    });
  });

  app.use('/api/auth', createAuthRouter(db));
  app.use('/api', createUserRouter(db));
  app.use('/api/payouts', createPayoutsRouter(db, config, fetchFn));
  app.use('/api/admin', createAdminRouter(db, config));
  app.use('/api/webhooks', createWebhooksRouter(db, config));

  return app;
}
