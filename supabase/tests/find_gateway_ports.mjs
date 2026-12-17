import { createServer } from 'node:net';
import { randomInt } from 'node:crypto';

async function available(port) {
  return await new Promise(resolve => {
    const server = createServer();
    server.once('error', () => resolve(false));
    server.listen(port, '0.0.0.0', () => server.close(() => resolve(true)));
  });
}

// Avoid Linux's usual ephemeral client-port range (32768-60999): another
// process can otherwise claim a probed port before Docker binds it.
// Supabase also uses adjacent default ports for auxiliary services.
const start = randomInt(0, 501);
for (let i = 0; i < 501; i++) {
  const base = 20000 + ((start + i) % 501) * 10;
  if ((await Promise.all(Array.from({ length: 10 }, (_, i) => available(base + i)))).every(Boolean)) {
    console.log(base);
    process.exit(0);
  }
}
throw new Error('No free local Supabase port range found');
