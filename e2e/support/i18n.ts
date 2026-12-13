import { readFileSync } from 'node:fs';
import { join } from 'node:path';

/**
 * The texts people see, read from the frontend's own Spanish dictionary (the default language), so the tests never
 * copy a text: if the wording changes there, the tests follow. The frontend repository sits next to this one.
 */
const dictionaryPath =
  process.env.POS_E2E_I18N ?? join(__dirname, '..', '..', '..', 'pointOfSales-frontend', 'public', 'i18n', 'es.json');
const dictionary: Record<string, string> = JSON.parse(readFileSync(dictionaryPath, 'utf8'));

export function t(key: string): string {
  const text = dictionary[key];
  if (text === undefined) {
    throw new Error(`Missing translation key in ${dictionaryPath}: ${key}`);
  }
  return text;
}
