-- Disposable local Supabase integration fixture. Never apply to a hosted project.
create type public."UserType" as enum ('CUSTOMER', 'WORKER');
create type public."JobType" as enum ('PLUMBING', 'ELECTRICAL', 'PAINTING', 'CARPENTRY', 'CLEANING', 'AC_REPAIR', 'APPLIANCE_REPAIR', 'OTHER');
create type public."JobStatus" as enum ('PENDING', 'ACCEPTED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED', 'DISPUTED');
create table public.users (
  id text primary key, name text, phone text, "userType" public."UserType", "updatedAt" timestamp
);
create table public.worker_profiles (
  id text primary key, "userId" text references public.users(id),
  skills text[], "isOnline" boolean, "isApproved" boolean, rating numeric, "totalJobs" integer,
  "totalEarnings" numeric, "lastLocUpdateMs" bigint, "updatedAt" timestamp
);
create table public.service_categories (id text primary key);
create table public.services (id text primary key);
create table public.customer_addresses (
  id text primary key, "userId" text references public.users(id), line1 text, line2 text,
  landmark text, city text, state text, pincode text
);
create table public.jobs (
  id text primary key, "customerId" text references public.users(id), "workerId" text references public.worker_profiles(id),
  status public."JobStatus", type public."JobType", description text, address text, lat double precision, lng double precision, "scheduledAt" timestamp,
  "createdAt" timestamp, "acceptedAt" timestamp, "startedAt" timestamp, "completedAt" timestamp,
  "updatedAt" timestamp, "estimatedPrice" numeric, "finalPrice" numeric,
  "addressId" text references public.customer_addresses(id)
);
create table public.booking_assignments (
  id text primary key,
  "jobId" text references public.jobs(id), "workerId" text references public.worker_profiles(id),
  "assignedAt" timestamp, "acceptedAt" timestamp, "startedAt" timestamp,
  "completedAt" timestamp, "updatedAt" timestamp
);
