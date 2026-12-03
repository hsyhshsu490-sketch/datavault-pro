import { createApp } from './app.js';
import { loadConfig } from './config.js';
import { createDatabase } from './db.js';

const config = loadConfig();
const db = createDatabase(config.dbPath);
const app = createApp(db, config);

app.listen(config.port, '0.0.0.0', () => {
  console.log(
    `DataVault Pro API listening on http://0.0.0.0:${config.port} (gateway=${config.payoutGatewayMode})`,
  );
});
