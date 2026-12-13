import en from '../../../../public/i18n/en.json';
import es from '../../../../public/i18n/es.json';

describe('translation files', () => {
  it('have exactly the same keys in Spanish and English', () => {
    const spanishKeys = Object.keys(es).sort();
    const englishKeys = Object.keys(en).sort();

    expect(englishKeys).toEqual(spanishKeys);
  });
});
