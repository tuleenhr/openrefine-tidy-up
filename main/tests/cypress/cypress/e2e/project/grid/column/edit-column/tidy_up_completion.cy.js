// Tidy Up – Kelvin: real OpenRefine/Duckling replies; HTTP failures and delayed completion are injected explicitly.
const REPLIES = {
  detect: {
    presets: ['22.2 °C', '22.2°C', '22.2 C', '22.2 degrees Celsius'],
    type: 'temperature',
  },
  preview: {
    previews: [
      {
        before: '72°F',
        row: 1,
        after: '22.2°C',
      },
      {
        before: '72°F',
        row: 2,
        after: '22.2°C',
      },
      {
        before: '72°F',
        row: 3,
        after: '22.2°C',
      },
      {
        before: '72°F',
        row: 4,
        after: '22.2°C',
      },
      {
        before: '72°F',
        row: 5,
        after: '22.2°C',
      },
      {
        before: '72°F',
        row: 6,
        after: '22.2°C',
      },
      {
        before: '72°F',
        row: 7,
        after: '22.2°C',
      },
      {
        before: '72°F',
        row: 8,
        after: '22.2°C',
      },
      {
        before: 'hot',
        row: 9,
        after: 'hot',
      },
      {
        before: 'hot',
        row: 10,
        after: 'hot',
      },
    ],
  },
  runs: [
    {
      apply: {
        resultId: '7eb63996-c183-454a-8073-da4cbb8e8152',
        code: 'pending',
      },
      result: {
        status: 'done',
        unsuccessfulCellCount: 2,
        historyEntry: {
          id: 1796881688849,
          description: "Tidy Up 8 cells in column Temperature to format 22.2°C; 2 cells couldn't be changed",
        },
      },
    },
    {
      apply: {
        resultId: 'b54dbad5-60aa-492a-a7a3-c80e4c6db2b3',
        code: 'pending',
      },
      result: {
        status: 'done',
        unsuccessfulCellCount: 2,
      },
    },
  ],
};
const SINGLE = {
  apply: {
    resultId: '83e4e432-cb54-4024-9ce0-af7dd73c7d6e',
    code: 'pending',
  },
  result: {
    status: 'done',
    unsuccessfulCellCount: 1,
    historyEntry: {
      id: 1796882050565,
      description: "Tidy Up 8 cells in column Temperature to format 22.2°C; 1 cells couldn't be changed",
    },
  },
};
const ZERO = {
  apply: {
    resultId: '4e62e90a-670c-4d6d-8840-83ab8eaf1e9c',
    code: 'pending',
  },
  result: {
    status: 'done',
    unsuccessfulCellCount: 0,
    historyEntry: {
      id: 1796881624789,
      description: 'Tidy Up 8 cells in column Temperature to format 22.2°C',
    },
  },
};
const WITH_UNDO = REPLIES.runs[0];
const WITHOUT_UNDO = REPLIES.runs[1];
const notification = () => cy.get('#notification [bind="undoDiv"]');
const description = () => notification().find('[bind="undoDescription"]');
const undo = () => notification().find('[bind="undoLink"]');

function stubTidyUp(run = WITH_UNDO, hotCount = 2, result = run.result) {
  cy.intercept('GET', '**/command/core/tidy-up-detect*', REPLIES.detect).as('detect');
  cy.intercept('GET', '**/command/core/tidy-up-preview*', {
    previews: REPLIES.preview.previews.slice(0, 8 + hotCount),
  }).as('preview');
  cy.intercept('POST', '**/command/core/tidy-up?*', run.apply).as('apply');
  cy.intercept('GET', '**/command/core/tidy-up-result*', result).as('completion');
}

function openTidyUp(hotCount = 2) {
  const data = [
    ['Temperature'],
    ...Array.from({ length: 8 }, () => ['72°F']),
    ...Array.from({ length: hotCount }, () => ['hot']),
  ];
  cy.loadAndVisitProject(data);
  cy.columnActionClick('Temperature', ['Edit column', 'Tidy Up']);
  cy.waitForDialogPanel();
  cy.wait('@detect');
  cy.get('select[bind="targetUnitSelect"]').select('C');
  cy.get('input[name="tidy-up-preset"]').eq(1).check();
  cy.wait('@preview');
}

function applyTidyUp() {
  cy.confirmDialogPanel();
  cy.wait('@apply');
}

describe(__filename, function () {
  it('shows the count and undoes the history entry from that run', function () {
    stubTidyUp();
    cy.intercept('POST', '**/command/core/undo-redo?*', { code: 'ok' }).as('undo');
    openTidyUp();
    applyTidyUp();
    cy.wait('@completion').its('request.query.resultId').should('eq', WITH_UNDO.apply.resultId);
    description().should('be.visible').and('have.text', "2 cells couldn't be changed");
    undo().should('be.visible').click();
    cy.wait('@undo').its('request.query.undoID').should('eq', String(WITH_UNDO.result.historyEntry.id));
  });

  it('shows a no-history count without retaining an earlier Undo action', function () {
    stubTidyUp(WITHOUT_UNDO);
    openTidyUp();
    cy.window().then((win) => win.ui.processPanel.showUndo(WITH_UNDO.result.historyEntry));
    cy.window().its('ui.processPanel._latestHistoryEntry.id').should('eq', WITH_UNDO.result.historyEntry.id);
    applyTidyUp();
    cy.wait('@completion');
    description().should('be.visible').and('have.text', "2 cells couldn't be changed");
    undo().should('not.be.visible');
    cy.window().its('ui.processPanel._latestHistoryEntry').should('be.null');
  });

  it('uses singular wording for one unsuccessful cell', function () {
    stubTidyUp(SINGLE, 1);
    openTidyUp(1);
    applyTidyUp();
    cy.wait('@completion');
    description().should('be.visible').and('have.text', "1 cell couldn't be changed");
  });

  it('does not show a count message for zero unsuccessful cells', function () {
    stubTidyUp(ZERO, 0);
    openTidyUp(0);
    applyTidyUp();
    cy.wait('@completion');
    description().should('not.contain', "couldn't be changed");
  });

  it('does not show a success count for an unavailable result, including failure or cancellation', function () {
    // Actual result command reply for a failed, canceled, expired or unknown run.
    stubTidyUp(WITH_UNDO, 2, { status: 'unavailable' });
    openTidyUp();
    applyTidyUp();
    cy.wait('@completion');
    description().should('not.contain', "couldn't be changed");
  });

  it('does not invent a successful count when fetching the result fails', function () {
    stubTidyUp();
    cy.intercept('GET', '**/command/core/tidy-up-result*', { statusCode: 503, body: '' }).as('failedResult');
    openTidyUp();
    applyTidyUp();
    cy.wait('@failedResult');
    description().should('not.contain', "couldn't be changed");
  });

  it('waits for process completion before retrieving and displaying the result', function () {
    stubTidyUp();
    openTidyUp();
    let release;
    let processRequested = false;
    let resultRequests = 0;
    const gate = new Promise((resolve) => {
      release = resolve;
    });
    cy.intercept('GET', '**/command/core/get-processes*', (req) => {
      processRequested = true;
      return gate.then(() => req.reply({ processes: [] }));
    }).as('processes');
    cy.intercept('GET', '**/command/core/tidy-up-result*', (req) => {
      resultRequests++;
      req.reply(WITH_UNDO.result);
    }).as('completion');
    applyTidyUp();
    cy.wrap(null).should(() => expect(processRequested).to.equal(true));
    description().should('not.contain', "couldn't be changed");
    cy.then(() => {
      expect(resultRequests).to.equal(0);
      release();
    });
    cy.wait('@processes');
    cy.wait('@completion');
    description().should('be.visible').and('have.text', "2 cells couldn't be changed");
  });

  it('keeps ordinary Undo notifications working after a notification without Undo', function () {
    stubTidyUp(WITHOUT_UNDO);
    openTidyUp();
    applyTidyUp();
    cy.wait('@completion');
    undo().should('not.be.visible');
    cy.window().then((win) => win.ui.processPanel.showUndo(WITH_UNDO.result.historyEntry));
    description().should('have.text', WITH_UNDO.result.historyEntry.description);
    undo().should('be.visible');
  });

  it('preserves the existing ordinary Undo notification', function () {
    cy.loadAndVisitProject([['Temperature'], ['72°F']]);
    cy.intercept('POST', '**/command/core/undo-redo?*', { code: 'ok' }).as('undo');
    cy.window().then((win) => win.ui.processPanel.showUndo(WITH_UNDO.result.historyEntry));
    description().should('be.visible').and('have.text', WITH_UNDO.result.historyEntry.description);
    undo().should('be.visible').click();
    cy.wait('@undo').its('request.query.undoID').should('eq', String(WITH_UNDO.result.historyEntry.id));
  });
});
