// Tidy Up – Kelvin: H6 temperature controls, using replies captured from OpenRefine and real Duckling.
const TEMPERATURES = [['Temperature'], ['72°F'], ['22 C'], ['22.2°C']];
const REPLIES = {
  detect: {
    presets: ['22.2 °C', '22.2°C', '22.2 C', '22.2 degrees Celsius'],
    type: 'temperature',
  },
  source: {
    previews: [
      {
        before: '72°F',
        row: 1,
        after: '72.0 °F',
      },
      {
        before: '22 C',
        row: 2,
        after: '22.0 °C',
      },
      {
        before: '22.2°C',
        row: 3,
        after: '22.2 °C',
      },
    ],
  },
  C: {
    previews: [
      {
        before: '72°F',
        row: 1,
        after: '22.2 °C',
      },
      {
        before: '22 C',
        row: 2,
        after: '22.0 °C',
      },
      {
        before: '22.2°C',
        row: 3,
        after: '22.2 °C',
      },
    ],
  },
  F: {
    previews: [
      {
        before: '72°F',
        row: 1,
        after: '72.0 °F',
      },
      {
        before: '22 C',
        row: 2,
        after: '71.6 °F',
      },
      {
        before: '22.2°C',
        row: 3,
        after: '72.0 °F',
      },
    ],
  },
};
const dialog = () => cy.get('body > .dialog-container > .dialog-frame');
const unit = () => dialog().find('select[bind="targetUnitSelect"]');
const apply = () => dialog().find('button[bind="okButton"]');
const preset = () => dialog().find('input[name="tidy-up-preset"]').first();

function stubTemperature() {
  cy.intercept('GET', '**/command/core/tidy-up-detect*', REPLIES.detect).as('detect');
  cy.intercept('GET', '**/command/core/tidy-up-preview*', (req) => {
    req.reply(REPLIES[req.query.targetUnit || 'source']);
  }).as('preview');
}

function openTemperature() {
  cy.loadAndVisitProject(TEMPERATURES);
  cy.columnActionClick('Temperature', ['Edit column', 'Tidy Up']);
  cy.waitForDialogPanel();
  cy.wait('@detect');
}

describe(__filename, function () {
  it('shows only the agreed unit choices for temperatures, with no conversion by default', function () {
    stubTemperature();
    openTemperature();
    unit().should('be.visible').and('have.value', '');
    unit()
      .find('option')
      .then(($options) => {
        expect([...$options].map((option) => [option.value, option.text])).to.deep.equal([
          ['', "Don't convert"],
          ['C', 'Celsius (°C)'],
          ['F', 'Fahrenheit (°F)'],
        ]);
      });
    dialog().find('label[bind="or_views_tidyUpConvertTo"]').should('have.text', 'Convert to');
    dialog().find('input[name="tidy-up-day-first"]').should('not.be.visible');
    preset().check();
    cy.wait('@preview').its('request.query.targetUnit').should('eq', '');
    dialog().find('.expression-preview-container').should('contain', '72.0 °F').and('contain', '22.0 °C');
  });

  ['', 'C', 'F'].forEach((target) => {
    it(`sends the selected target '${target}' on preview and apply, keeping the format`, function () {
      stubTemperature();
      cy.intercept('POST', '**/command/core/tidy-up?*', { code: 'pending' }).as('apply');
      openTemperature();
      unit().select(target);
      apply().should('be.disabled');
      preset().check();
      cy.wait('@preview').its('request.query').should('include', {
        type: 'temperature',
        format: '22.2 °C',
        targetUnit: target,
      });
      apply().should('not.be.disabled').click();
      cy.wait('@apply').its('request.query').should('include', {
        type: 'temperature',
        format: '22.2 °C',
        targetUnit: target,
      });
    });
  });

  it('keeps the chosen format and refreshes the preview when switching units and returning to no conversion', function () {
    stubTemperature();
    openTemperature();
    preset().check();
    cy.wait('@preview');
    for (const target of ['C', 'F', '']) {
      unit().select(target);
      cy.wait('@preview').its('request.query').should('include', { targetUnit: target, format: '22.2 °C' });
      preset().should('be.checked');
      const after = REPLIES[target || 'source'].previews[0].after;
      dialog().find('.expression-preview-container tr').eq(1).should('contain', after);
    }
  });

  it('keeps Apply off when the new unit preview fails', function () {
    stubTemperature();
    openTemperature();
    preset().check();
    cy.wait('@preview');
    apply().should('not.be.disabled');
    cy.intercept('GET', '**/command/core/tidy-up-preview*', { error: "Couldn't reach API" }).as('failedPreview');
    unit().select('C');
    cy.wait('@failedPreview');
    dialog().should('contain', "Couldn't reach API");
    apply().should('be.disabled');
  });

  it('ignores a late unit preview and keeps Apply off while the current preview is pending', function () {
    stubTemperature();
    openTemperature();
    preset().check();
    cy.wait('@preview');
    cy.intercept('GET', '**/command/core/tidy-up-preview*', (req) => {
      if (req.query.targetUnit === 'C') {
        req.alias = 'slowCelsius';
        req.reply({ delay: 1200, body: REPLIES.C });
      } else {
        req.alias = 'fastFahrenheit';
        req.reply(REPLIES.F);
      }
    });
    unit().select('C');
    apply().should('be.disabled');
    unit().select('F');
    cy.wait('@fastFahrenheit');
    cy.wait('@slowCelsius');
    unit().should('have.value', 'F');
    preset().should('be.checked');
    dialog().find('.expression-preview-container').should('contain', '71.6 °F').and('not.contain', '22.0 °C');
    apply().should('not.be.disabled');
  });

  ['date', 'price'].forEach((type) => {
    it(`hides temperature conversion for ${type} columns`, function () {
      // Copy of existing date/price detect replies used by tidy_up.cy.js.
      const presets = type === 'date' ? ['yyyy-MM-dd'] : ['$1234.00'];
      cy.intercept('GET', '**/command/core/tidy-up-detect*', { type, presets }).as('detect');
      openTemperature();
      // The "Convert to" row is shared with currency conversion, so check the temperature dropdown itself
      dialog().find('[bind="targetUnitSelect"]').should('not.be.visible');
    });
  });
});
