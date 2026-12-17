-- The shared Prisma Job model may not have a scheduling column yet.
-- Keep legacy bookings valid without inventing a scheduled time.
alter table public.jobs add column if not exists "scheduledAt" timestamp without time zone;
