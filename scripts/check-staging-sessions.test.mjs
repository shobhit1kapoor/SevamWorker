import test from 'node:test';
import assert from 'node:assert/strict';
import { validateStaging, checkSessions } from './check-staging-sessions.mjs';

const ticket = '00000000-0000-0000-0000-000000000001';
const tokens = ['a.b.c', 'd.e.f'];
test('staging validation rejects production and duplicate tokens', () => {
  assert.throws(() => validateStaging('https://jvuhiqltwufzsjxhadga.supabase.co', 'sb_publishable_test', tokens, ticket));
  assert.throws(() => validateStaging('https://example.supabase.co', 'sb_publishable_test', [tokens[0], tokens[0]], ticket));
});

test('checks two identities and cross-account access without returning sensitive data', async () => {
  const fetcher = async (url, options) => {
    const a = options.headers.Authorization.endsWith(tokens[0]);
    if (url.endsWith('/auth/v1/user')) return Response.json({ id: a ? 'a' : 'b', phone_confirmed_at: 'now' });
    if (url.endsWith('/partner-profile')) return Response.json({ partner: { id: a ? 'wa' : 'wb' }, user: { id: a ? 'a' : 'b' } });
    if (url.includes('partner-support?')) return a ? new Response(null, { status: 404 }) : Response.json({ ticket: { id: ticket } });
    if (url.includes('/rest/')) return Response.json([]);
    if (url.endsWith('/partner-jobs')) return Response.json({ active: [], requests: [], completed: [] });
    if (url.endsWith('/partner-earnings')) return Response.json({ summary: {}, jobs: [] });
    if (url.endsWith('/partner-inbox')) return Response.json({ notifications: [] });
    return Response.json({ tickets: [] });
  };
  assert.ok((await checkSessions('https://example.supabase.co', 'public', tokens, ticket, fetcher)).every(c => c.ok));
  const leaky = async (url, options) => url.includes('/rest/') ? Response.json([{ id: 'wb' }]) : fetcher(url, options);
  assert.equal((await checkSessions('https://example.supabase.co', 'public', tokens, ticket, leaky)).at(-1).ok, false);
});
