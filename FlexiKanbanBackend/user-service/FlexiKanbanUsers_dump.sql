--
-- PostgreSQL database dump
--

\restrict ljpMrWvbtuRwOdPu1dk1IK0U21mV1fXvhpWAFqzt73fIx1moHKbiumxzdXwtuaz

-- Dumped from database version 16.10
-- Dumped by pg_dump version 16.10

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: app_user; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.app_user (
    id uuid NOT NULL,
    name text NOT NULL,
    locked boolean DEFAULT false NOT NULL,
    enable boolean DEFAULT true NOT NULL,
    ended_game boolean DEFAULT false NOT NULL,
    avatar_url text,
    updated_at timestamp without time zone
);


--
-- Name: confirmation_token; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.confirmation_token (
    confirmation_token_pkey uuid NOT NULL,
    app_user_id uuid NOT NULL,
    token text NOT NULL,
    confirmed_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    expires_at timestamp without time zone NOT NULL
);


--
-- Name: data_secret; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.data_secret (
    id uuid NOT NULL,
    password text NOT NULL,
    salt text NOT NULL
);


--
-- Name: outbox; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.outbox (
    id bigint NOT NULL,
    aggregate_id text NOT NULL,
    type text NOT NULL,
    payload_after text,
    payload_before text,
    status text NOT NULL,
    retries integer DEFAULT 0 NOT NULL,
    created_at timestamp with time zone NOT NULL
);


--
-- Name: outbox_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.outbox_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: outbox_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.outbox_id_seq OWNED BY public.outbox.id;


--
-- Name: refresh_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.refresh_tokens (
    id uuid NOT NULL,
    token text NOT NULL,
    email text NOT NULL,
    expiry_date timestamp with time zone NOT NULL
);


--
-- Name: roles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.roles (
    id uuid NOT NULL,
    app_user_role jsonb
);


--
-- Name: who; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.who (
    id uuid NOT NULL,
    email text NOT NULL,
    recent_messages jsonb
);


--
-- Name: outbox id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.outbox ALTER COLUMN id SET DEFAULT nextval('public.outbox_id_seq'::regclass);


--
-- Name: 130808; Type: BLOB; Schema: -; Owner: -
--

SELECT pg_catalog.lo_create('130808');


--
-- Name: 130809; Type: BLOB; Schema: -; Owner: -
--

SELECT pg_catalog.lo_create('130809');


--
-- Name: 130810; Type: BLOB; Schema: -; Owner: -
--

SELECT pg_catalog.lo_create('130810');


--
-- Name: 130811; Type: BLOB; Schema: -; Owner: -
--

SELECT pg_catalog.lo_create('130811');


--
-- Name: 130812; Type: BLOB; Schema: -; Owner: -
--

SELECT pg_catalog.lo_create('130812');


--
-- Data for Name: app_user; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.app_user VALUES ('4b880f36-c22d-4d62-acdc-0874fa7c9737', 'Aaaa', false, true, false, NULL, '2025-10-26 16:06:00.936693');


--
-- Data for Name: confirmation_token; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.confirmation_token VALUES ('aae638c4-0d18-4a8a-a53e-432a0629cc2a', '4b880f36-c22d-4d62-acdc-0874fa7c9737', '00f355bb-a7c1-4ccc-8d0b-7e17f4ad4ef4', '2025-10-26 16:04:46.1916', '2025-10-26 16:02:25.051351', '2025-10-26 16:17:25.051373');


--
-- Data for Name: data_secret; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.data_secret VALUES ('4b880f36-c22d-4d62-acdc-0874fa7c9737', '$2a$10$Dvg5hZFVTlVD5E9A49HEDuOkUiGLlIz3Ky/hDvCAEYaeJVFbI6awG', 'xhrmzvlSK6xqzZWYsFQc9w==');


--
-- Data for Name: outbox; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.outbox VALUES (2, '4b880f36-c22d-4d62-acdc-0874fa7c9737', 'CREATED', 'CiQ0Yjg4MGYzNi1jMjJkLTRkNjItYWNkYy0wODc0ZmE3Yzk3MzcSB0RtaXRyaWkiFWl0d2FzbmVhcjc4QGdtYWlsLmNvbSgB', NULL, 'PROCESSING', 0, '2025-10-26 16:02:25.056664+00');
INSERT INTO public.outbox VALUES (3, '4b880f36-c22d-4d62-acdc-0874fa7c9737', 'UPDATED', 'CiQ0Yjg4MGYzNi1jMjJkLTRkNjItYWNkYy0wODc0ZmE3Yzk3MzcSB0RtaXRyaWkiFWl0d2FzbmVhcjc4QGdtYWlsLmNvbTAB', 'CiQ0Yjg4MGYzNi1jMjJkLTRkNjItYWNkYy0wODc0ZmE3Yzk3MzcSB0RtaXRyaWkiFWl0d2FzbmVhcjc4QGdtYWlsLmNvbSgB', 'PROCESSING', 0, '2025-10-26 16:04:46.303729+00');
INSERT INTO public.outbox VALUES (4, '4b880f36-c22d-4d62-acdc-0874fa7c9737', 'UPDATED', 'CiQ0Yjg4MGYzNi1jMjJkLTRkNjItYWNkYy0wODc0ZmE3Yzk3MzcSBEFhYWEiFWl0d2FzbmVhcjc4QGdtYWlsLmNvbTAB', 'CiQ0Yjg4MGYzNi1jMjJkLTRkNjItYWNkYy0wODc0ZmE3Yzk3MzcSB0RtaXRyaWkiFWl0d2FzbmVhcjc4QGdtYWlsLmNvbTAB', 'PROCESSING', 0, '2025-10-26 16:06:00.930146+00');


--
-- Data for Name: refresh_tokens; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.refresh_tokens VALUES ('2a8260b5-4d51-4ad6-bfd8-1bcc0d8dde58', 'faa327ee-8c61-4e5d-9680-6d7b076b4240', 'itwasnear78@gmail.com', '2025-11-02 16:16:57.249657+00');


--
-- Data for Name: roles; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.roles VALUES ('4b880f36-c22d-4d62-acdc-0874fa7c9737', '{"roles": ["USER"]}');


--
-- Data for Name: who; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.who VALUES ('4b880f36-c22d-4d62-acdc-0874fa7c9737', 'itwasnear78@gmail.com', '{}');


--
-- Name: outbox_id_seq; Type: SEQUENCE SET; Schema: public; Owner: -
--

SELECT pg_catalog.setval('public.outbox_id_seq', 4, true);


--
-- Data for Name: BLOBS; Type: BLOBS; Schema: -; Owner: -
--

BEGIN;

SELECT pg_catalog.lo_open('130808', 131072);
SELECT pg_catalog.lowrite(0, '\x0a2430613430646337362d623964302d346163372d386437332d6531373037326138663437611207446d6974726969221569747761736e656172373840676d61696c2e636f6d2801');
SELECT pg_catalog.lo_close(0);

SELECT pg_catalog.lo_open('130809', 131072);
SELECT pg_catalog.lowrite(0, '\x0a2430613430646337362d623964302d346163372d386437332d6531373037326138663437611207446d6974726969221569747761736e656172373840676d61696c2e636f6d3001');
SELECT pg_catalog.lo_close(0);

SELECT pg_catalog.lo_open('130810', 131072);
SELECT pg_catalog.lowrite(0, '\x0a2430613430646337362d623964302d346163372d386437332d6531373037326138663437611207446d6974726969221569747761736e656172373840676d61696c2e636f6d2801');
SELECT pg_catalog.lo_close(0);

SELECT pg_catalog.lo_open('130811', 131072);
SELECT pg_catalog.lowrite(0, '\x0a2430613430646337362d623964302d346163372d386437332d65313730373261386634376112056974776173221569747761736e656172373840676d61696c2e636f6d3001');
SELECT pg_catalog.lo_close(0);

SELECT pg_catalog.lo_open('130812', 131072);
SELECT pg_catalog.lowrite(0, '\x0a2430613430646337362d623964302d346163372d386437332d6531373037326138663437611207446d6974726969221569747761736e656172373840676d61696c2e636f6d3001');
SELECT pg_catalog.lo_close(0);

COMMIT;

--
-- Name: app_user app_user_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.app_user
    ADD CONSTRAINT app_user_pkey PRIMARY KEY (id);


--
-- Name: confirmation_token confirmation_token_app_user_id_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.confirmation_token
    ADD CONSTRAINT confirmation_token_app_user_id_key UNIQUE (app_user_id);


--
-- Name: confirmation_token confirmation_token_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.confirmation_token
    ADD CONSTRAINT confirmation_token_pkey PRIMARY KEY (confirmation_token_pkey);


--
-- Name: data_secret data_secret_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.data_secret
    ADD CONSTRAINT data_secret_pkey PRIMARY KEY (id);


--
-- Name: outbox outbox_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.outbox
    ADD CONSTRAINT outbox_pkey PRIMARY KEY (id);


--
-- Name: refresh_tokens refresh_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT refresh_tokens_pkey PRIMARY KEY (id);


--
-- Name: refresh_tokens refresh_tokens_token_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.refresh_tokens
    ADD CONSTRAINT refresh_tokens_token_key UNIQUE (token);


--
-- Name: roles roles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_pkey PRIMARY KEY (id);


--
-- Name: who who_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.who
    ADD CONSTRAINT who_pkey PRIMARY KEY (id);


--
-- Name: outbox_status_created_at_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX outbox_status_created_at_idx ON public.outbox USING btree (status, created_at);


--
-- Name: confirmation_token confirmation_token_app_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.confirmation_token
    ADD CONSTRAINT confirmation_token_app_user_id_fkey FOREIGN KEY (app_user_id) REFERENCES public.app_user(id);


--
-- Name: data_secret data_secret_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.data_secret
    ADD CONSTRAINT data_secret_id_fkey FOREIGN KEY (id) REFERENCES public.app_user(id);


--
-- Name: roles roles_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_id_fkey FOREIGN KEY (id) REFERENCES public.app_user(id);


--
-- Name: who who_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.who
    ADD CONSTRAINT who_id_fkey FOREIGN KEY (id) REFERENCES public.app_user(id);


--
-- PostgreSQL database dump complete
--

\unrestrict ljpMrWvbtuRwOdPu1dk1IK0U21mV1fXvhpWAFqzt73fIx1moHKbiumxzdXwtuaz

