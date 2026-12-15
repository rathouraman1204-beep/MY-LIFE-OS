import { useState } from 'react';
import { Bell, MapPin } from 'lucide-react';
import { Button, Card, Input, Field } from '@/components/ui';
import { cloud } from '@/sync/cloud';
import { usePhone, setPush, saveSite, removeSite } from '@/sync/phone';
import { useSyncStore } from '@/stores/useSyncStore';

export function PhoneServices() {
  const { site, push, message } = usePhone();
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState('');
  const [title, setTitle] = useState('');
  const [when, setWhen] = useState('');
  const user = useSyncStore((s) => s.userId);
  async function run(action: () => Promise<unknown>, success = '') {
    setBusy(true);
    setFeedback('');
    try {
      await action();
      setFeedback(success);
    } catch (e) {
      setFeedback(e instanceof Error ? e.message : 'Please check phone permissions and try again.');
    } finally {
      setBusy(false);
    }
  }
  return (
    <Card>
      <details className="device-section">
        <summary>
          <Bell size={17} />
          Phone notifications
        </summary>
        <p>
          {user
            ? 'Notify me when a Pomodoro ends or a reminder is due. Lock screen details are private by default.'
            : 'Cloud reminders need a connected account and an installed browser app.'}
        </p>
        {user && (
          <>
            <div className="flex flex-wrap gap-2">
              <Button
                size="sm"
                disabled={busy}
                onClick={() =>
                  void run(
                    () => setPush(!push),
                    push ? 'Notifications disabled.' : 'This device is registered.',
                  )
                }
              >
                {push ? 'Disable notifications' : 'Enable notifications'}
              </Button>
              {push && (
                <Button
                  size="sm"
                  variant="secondary"
                  disabled={busy}
                  onClick={() =>
                    void run(
                      () =>
                        cloud('/reminders', {
                          category: 'test',
                          title: 'Test notification',
                          body: 'Life OS is ready.',
                          scheduledFor: new Date().toISOString(),
                        }),
                      'Test queued. Allow a minute for delivery.',
                    )
                  }
                >
                  Send test
                </Button>
              )}
            </div>
            {push && (
              <form
                className="mt-4 space-y-3"
                onSubmit={(e) => {
                  e.preventDefault();
                  void run(async () => {
                    if (Date.parse(when) <= Date.now()) throw Error('Choose a future time.');
                    await cloud('/reminders', {
                      category: 'personal',
                      title,
                      body: title,
                      scheduledFor: new Date(when).toISOString(),
                    });
                    setTitle('');
                    setWhen('');
                  }, 'Reminder scheduled.');
                }}
              >
                <Field label="Reminder">
                  <Input required maxLength={100} value={title} onChange={(e) => setTitle(e.target.value)} />
                </Field>
                <Field label="Local time">
                  <Input
                    required
                    type="datetime-local"
                    value={when}
                    onChange={(e) => setWhen(e.target.value)}
                  />
                </Field>
                <Button disabled={busy} type="submit" size="sm">
                  Schedule
                </Button>
              </form>
            )}
          </>
        )}
      </details>
      <details className="device-section">
        <summary>
          <MapPin size={17} />
          Work location
        </summary>
        <p>
          {user
            ? 'Set your current position as your workplace. This saves one location to your private account and records arrivals and departures within 150 m while the app is open.'
            : 'Automatic attendance needs a connected account. You can still log a shift in Work.'}
        </p>
        {user &&
          (site ? (
            <div className="device-row">
              <a
                target="_blank"
                rel="noreferrer"
                href={
                  'https://www.google.com/maps/search/?api=1&query=' + site.latitude + ',' + site.longitude
                }
              >
                View in Maps ↗
              </a>
              <Button
                size="sm"
                variant="secondary"
                disabled={busy}
                onClick={() => void run(removeSite, 'Location monitoring stopped.')}
              >
                Stop monitoring
              </Button>
            </div>
          ) : (
            <Button
              size="sm"
              disabled={busy}
              onClick={() =>
                void run(async () => {
                  if (!navigator.geolocation) throw Error('Use an HTTPS browser with location support.');
                  const pos = await new Promise<GeolocationPosition>((resolve, reject) =>
                    navigator.geolocation.getCurrentPosition(resolve, reject, {
                      enableHighAccuracy: true,
                      timeout: 20000,
                    }),
                  );
                  await saveSite(pos.coords);
                })
              }
            >
              Use my location & enable
            </Button>
          ))}
      </details>
      {(feedback || message || busy) && (
        <p role="status" className="mt-3 text-sm">
          {busy ? 'Working…' : feedback || message}
        </p>
      )}
    </Card>
  );
}
