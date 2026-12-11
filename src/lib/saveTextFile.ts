import { androidCommand, directAndroid } from './androidTimers';

export function saveTextFile(text: string, mime: string, name: string) {
  if (directAndroid) {
    androidCommand('export', JSON.stringify({ text, mime, name }));
    return false;
  }
  const url = URL.createObjectURL(new Blob([text], { type: mime + ';charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
  return true;
}
