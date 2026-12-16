-- Disposable database only. The shared tables come from Prisma's generated DDL.
create role anon;
create role authenticated;
create role service_role;
create schema auth;
create table auth.users (id uuid primary key);
create function auth.uid() returns uuid language sql stable as $$
  select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid
$$;
create schema storage;
create table storage.buckets (
  id text primary key, name text, public boolean, file_size_limit bigint, allowed_mime_types text[]
);
create schema extensions;
create extension pgcrypto with schema extensions;
set search_path = public, extensions, pg_temp;
