-- Configure life_os_api_url (the project URL) , life_os_gateway_jwt and life_os_cron_secret in Vault first.
create extension if not exists pg_cron;
create extension if not exists pg_net;
select cron.schedule('life-os-reminders', '* * * * *', $job$
  select net.http_post(
    url := (select decrypted_secret from vault.decrypted_secrets where name='life_os_api_url')||'/functions/v1/cron-dispatcher',
    headers := jsonb_build_object('Authorization','Bearer '||(select decrypted_secret from vault.decrypted_secrets where name='life_os_gateway_jwt'),'Content-Type','application/json','X-Cron-Secret',
      (select decrypted_secret from vault.decrypted_secrets where name='life_os_cron_secret')),
    body := '{}'::jsonb
  );
$job$);
