// Tidy Up dialog: the month-first / day-first toggle and the currency to convert prices to.
// Detect and preview replies are stubbed so the test runs without Duckling.
// Each stub is a copy of what OpenRefine answered with real Duckling for the column below.
const DATES = [['When'], ['03/05/2026'], ['04/06/2026'], ['01/02/2026']];

const DETECT_DATE = {
  presets: ['yyyy-MM-dd', 'MM/dd/yyyy', 'dd/MM/yyyy', 'MMMM d, yyyy', 'dd-MM-yyyy', 'dd.MM.yyyy'],
  type: 'date',
};
const DETECT_UNSUPPORTED = { type: 'unsupported' };
// Real reply for a column of $12, 12.50 EUR, £5, $1.5M
const DETECT_PRICE = {
  presets: ['$1234.00', '1234.00 USD', 'USD 1234.00', '$1,234.00', '1.234,00 €'],
  type: 'price',
};
const PREVIEW_MONTH_FIRST = {
  previews: [
    { after: '2026-03-05', row: 1, before: '03/05/2026' },
    { after: '2026-04-06', row: 2, before: '04/06/2026' },
    { after: '2026-01-02', row: 3, before: '01/02/2026' },
  ],
};
const PREVIEW_DAY_FIRST = {
  previews: [
    { after: '2026-05-03', row: 1, before: '03/05/2026' },
    { after: '2026-06-04', row: 2, before: '04/06/2026' },
    { after: '2026-02-01', row: 3, before: '01/02/2026' },
  ],
};

// [START] Tidy Up – Tuleen: real replies (Duckling and Frankfurter, 12/9/2026) for the price column below
const PRICES = [['Price'], ['12 riyal'], ['12.50 EUR'], ['€3'], ['$12'], ['free']];
const PREVIEW_PRICE = {
  previews: [
    { after: 'SAR 12.00', before: '12 riyal', row: 1 },
    { after: '€12.50', before: '12.50 EUR', row: 2 },
    { after: '€3.00', before: '€3', row: 3 },
    { after: '$12.00', before: '$12', row: 4 },
    { after: 'free', before: 'free', row: 5 },
  ],
};
const PREVIEW_PRICE_TO_USD = {
  rate: '1 EUR = 1.0866 USD (2026-12-10)',
  previews: [
    { after: '$3.20', before: '12 riyal', row: 1 },
    { after: '$13.58', before: '12.50 EUR', row: 2 },
    { after: '$3.26', before: '€3', row: 3 },
    { after: '$12.00', before: '$12', row: 4 },
    { after: 'free', before: 'free', row: 5 },
  ],
};
// [END]
// What the preview command answers when Duckling can't be reached
const PREVIEW_FAILED = { error: "Couldn't reach API" };

const dialog = () => cy.get('body > .dialog-container > .dialog-frame');
const monthFirst = () => dialog().find('input[name="tidy-up-day-first"][value="false"]');
const dayFirst = () => dialog().find('input[name="tidy-up-day-first"][value="true"]');

// Answers detect and preview by the request's dayFirst parameter
function stubTidyUp({
  detectMonthFirst = DETECT_DATE,
  detectDayFirst = DETECT_DATE,
  previewMonthFirst = PREVIEW_MONTH_FIRST,
  previewDayFirst = PREVIEW_DAY_FIRST,
} = {}) {
  cy.intercept('GET', '**/command/core/tidy-up-detect*', (req) => {
    req.reply(req.query.dayFirst === 'true' ? detectDayFirst : detectMonthFirst);
  }).as('detect');
  cy.intercept('GET', '**/command/core/tidy-up-preview*', (req) => {
    req.reply(req.query.dayFirst === 'true' ? previewDayFirst : previewMonthFirst);
  }).as('preview');
}

function openTidyUp() {
  cy.loadAndVisitProject(DATES);
  cy.columnActionClick('When', ['Edit column', 'Tidy Up']);
  cy.waitForDialogPanel();
}

// [START] Tidy Up – Tuleen: a price column, with the preview answered by the request's targetCurrency
const currency = () => dialog().find('select[name="tidy-up-currency"]');
const unitSelect = () => dialog().find('select[bind="targetUnitSelect"]');
// Real reply for a column of 72°F, 22 C, 98.6 degrees Fahrenheit, 100°F
const DETECT_TEMPERATURE = {
  presets: ['22.2 °C', '22.2°C', '22.2 C', '22.2 degrees Celsius'],
  type: 'temperature',
};
const rateLine = () => dialog().find('p[bind="rateLine"]');

function openTidyUpForPrices() {
  cy.intercept('GET', '**/command/core/tidy-up-detect*', DETECT_PRICE).as('detect');
  cy.intercept('GET', '**/command/core/tidy-up-preview*', (req) => {
    req.reply(req.query.targetCurrency === 'USD' ? PREVIEW_PRICE_TO_USD : PREVIEW_PRICE);
  }).as('preview');
  cy.loadAndVisitProject(PRICES);
  cy.columnActionClick('Price', ['Edit column', 'Tidy Up']);
  cy.waitForDialogPanel();
  cy.wait('@detect');
}
// [END]

describe(__filename, function () {
  it('hides the toggle when the column is not detected as dates', function () {
    stubTidyUp({ detectMonthFirst: DETECT_UNSUPPORTED });
    openTidyUp();
    cy.wait('@detect');
    dialog().should('contain', 'Tidy Up does not work for this column.');
    dialog().find('input[name="tidy-up-day-first"]').should('not.be.visible');
  });

  it('shows the toggle once the column is detected as dates, month first by default', function () {
    stubTidyUp();
    openTidyUp();
    cy.wait('@detect').its('request.query.dayFirst').should('eq', 'false');
    monthFirst().should('be.visible').and('be.checked').next('label').should('have.text', 'Month first (US)');
    dayFirst().should('be.visible').and('not.be.checked').next('label').should('have.text', 'Day first');
  });

  it('hides the toggle for a price column', function () {
    stubTidyUp({ detectMonthFirst: DETECT_PRICE });
    openTidyUp();
    cy.wait('@detect');
    dialog().find('input[name="tidy-up-preset"][value="$1,234.00"]').should('be.visible');
    monthFirst().should('not.be.visible');
    dayFirst().should('not.be.visible');
  });

  it('keeps the format, detects again and shows the day-first preview when switched', function () {
    stubTidyUp();
    openTidyUp();
    cy.wait('@detect');
    dialog().find('input[name="tidy-up-preset"][value="yyyy-MM-dd"]').check();
    cy.wait('@preview');
    dialog().find('.expression-preview-container').should('contain', '2026-03-05');

    dayFirst().check();
    cy.wait('@detect').its('request.query.dayFirst').should('eq', 'true');
    cy.wait('@preview').its('request.query').should('include', { dayFirst: 'true', format: 'yyyy-MM-dd' });
    dialog().find('input[name="tidy-up-preset"][value="yyyy-MM-dd"]').should('be.checked');
    dialog().find('.expression-preview-container').should('contain', '2026-05-03').and('not.contain', '2026-03-05');
    dialog().find('button[bind="okButton"]').should('not.be.disabled');
  });

  it('sends dayFirst when applying', function () {
    stubTidyUp();
    cy.intercept('POST', '**/command/core/tidy-up?*', { code: 'pending' }).as('apply');
    openTidyUp();
    cy.wait('@detect');
    dialog().find('input[name="tidy-up-preset"][value="yyyy-MM-dd"]').check();
    dayFirst().check();
    cy.wait('@preview');
    cy.wait('@preview');
    cy.confirmDialogPanel();
    cy.wait('@apply').its('request.query').should('include', { dayFirst: 'true', format: 'yyyy-MM-dd', type: 'date' });
  });

  it('keeps the toggle and turns Apply off when day first is not dates', function () {
    stubTidyUp({ detectDayFirst: DETECT_UNSUPPORTED });
    openTidyUp();
    cy.wait('@detect');
    dialog().find('input[name="tidy-up-preset"][value="yyyy-MM-dd"]').check();
    cy.wait('@preview');
    dayFirst().check();
    cy.wait('@detect');
    dialog().should('contain', 'Tidy Up does not work for this column.');
    monthFirst().should('be.visible');
    dialog().find('button[bind="okButton"]').should('be.disabled');
  });

  // [START] Tidy Up – Tuleen: currency conversion
  it('hides Convert to for a date column', function () {
    stubTidyUp();
    openTidyUp();
    cy.wait('@detect');
    dialog().find('input[name="tidy-up-preset"][value="yyyy-MM-dd"]').should('be.visible');
    currency().should('not.be.visible');
  });

  it("shows Convert to for a price column, set to Don't convert", function () {
    openTidyUpForPrices();
    currency().should('be.visible').and('have.value', '');
    currency().find('option:selected').should('have.text', "Don't convert");
    currency().find('option').should('have.length', 16);
    dialog().should('contain', 'Convert to');
  });

  it('shows the converted preview and its rate when a currency is chosen', function () {
    openTidyUpForPrices();
    dialog().find('input[name="tidy-up-preset"][value="$1,234.00"]').check();
    cy.wait('@preview');
    dialog().find('.expression-preview-container').should('contain', '€12.50');
    rateLine().should('not.be.visible');

    currency().select('USD');
    cy.wait('@preview').its('request.query').should('include', { targetCurrency: 'USD', format: '$1,234.00' });
    dialog().find('.expression-preview-container').should('contain', '$13.58').and('not.contain', '€12.50');
    rateLine().should('be.visible').and('have.text', 'Rate: 1 EUR = 1.0866 USD (2026-12-10)');

    currency().select('');
    cy.wait('@preview');
    dialog().find('.expression-preview-container').should('contain', '€12.50');
    rateLine().should('not.be.visible');
  });

  it('shows only the currency dropdown for a price column', function () {
    openTidyUpForPrices();
    currency().should('be.visible');
    unitSelect().should('not.be.visible');
    dialog().find('h3:visible').filter(':contains("Convert to")').should('have.length', 1);
  });

  it('shows only the temperature dropdown for a temperature column', function () {
    cy.intercept('GET', '**/command/core/tidy-up-detect*', DETECT_TEMPERATURE).as('detect');
    openTidyUp();
    cy.wait('@detect');
    unitSelect().should('be.visible');
    currency().should('not.be.visible');
    dialog().find('h3:visible').filter(':contains("Convert to")').should('have.length', 1);
  });

  it('sends targetCurrency when applying', function () {
    cy.intercept('POST', '**/command/core/tidy-up?*', { code: 'pending' }).as('apply');
    openTidyUpForPrices();
    dialog().find('input[name="tidy-up-preset"][value="$1,234.00"]').check();
    currency().select('USD');
    cy.wait('@preview');
    cy.wait('@preview');
    cy.confirmDialogPanel();
    cy.wait('@apply')
      .its('request.query')
      .should('include', { targetCurrency: 'USD', type: 'price', format: '$1,234.00' });
  });
  // [END]

  // [START] Tidy Up – Tuleen: Apply is only on after a preview succeeds (found in Kelvin's review)
  it('keeps Apply off when the preview fails', function () {
    stubTidyUp({ previewMonthFirst: PREVIEW_FAILED });
    openTidyUp();
    cy.wait('@detect');
    dialog().find('input[name="tidy-up-preset"][value="yyyy-MM-dd"]').check();
    cy.wait('@preview');
    dialog().should('contain', "Couldn't reach API");
    dialog().find('button[bind="okButton"]').should('be.disabled');
  });

  it('turns Apply off when the preview fails after switching to day first', function () {
    stubTidyUp({ previewDayFirst: PREVIEW_FAILED });
    openTidyUp();
    cy.wait('@detect');
    dialog().find('input[name="tidy-up-preset"][value="yyyy-MM-dd"]').check();
    cy.wait('@preview');
    dialog().find('button[bind="okButton"]').should('not.be.disabled');

    dayFirst().check();
    cy.wait('@detect');
    cy.wait('@preview');
    dialog().should('contain', "Couldn't reach API");
    dialog().find('button[bind="okButton"]').should('be.disabled');
  });
  // [END]
});
