#!/usr/bin/env node
// Run with: node --test scripts/check-clear-changes-requested-tests.js

'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const WORKFLOW = path.join(__dirname, '..', '.github', 'workflows', 'clear-changes-requested.yml');
const HEAD_A = 'a'.repeat(40);
const HEAD_B = 'b'.repeat(40);
const HEAD_C = 'c'.repeat(40);
const T1 = '2026-12-28T10:00:00Z';
const T2 = '2026-12-28T10:01:00Z';
const T3 = '2026-12-28T10:02:00Z';
const T4 = '2026-12-28T10:03:00Z';

function workflowScript() {
  const lines = fs.readFileSync(WORKFLOW, 'utf8').split(/\r?\n/);
  const start = lines.findIndex(line => /^\s*script:\s*\|\s*$/.test(line));
  assert.notEqual(start, -1, 'clear-changes-requested.yml has no script block');
  const keyIndent = lines[start].match(/^\s*/)[0].length;
  const body = [];
  for (let i = start + 1; i < lines.length; i += 1) {
    const line = lines[i];
    if (line.trim() !== '' && line.match(/^\s*/)[0].length <= keyIndent) break;
    body.push(line);
  }
  while (body.length && body[body.length - 1].trim() === '') body.pop();
  const indent = Math.min(...body.filter(line => line.trim() !== '').map(line => line.match(/^\s*/)[0].length));
  return body.map(line => (line.trim() === '' ? '' : line.slice(indent))).join('\n');
}

const AsyncFunction = Object.getPrototypeOf(async function () {}).constructor;

async function runWorkflow({
  mode = 'workflow_run',
  pull = 529,
  branch = 'fix/187-second-way-up',
  reviews = [],
  heads = [HEAD_B],
  openPulls = null,
}) {
  const dismissed = [];
  const warnings = [];
  let getCalls = 0;
  const pulls = openPulls ?? [{ number: pull, headSha: HEAD_B, headOwner: 'mnimar', headBranch: branch }];
  const github = {
    rest: {
      pulls: {
        list: async params => {
          assert.equal(params.state, 'open');
          let data = pulls.map(item => ({
            number: item.number,
            head: { sha: item.headSha, ref: item.headBranch, repo: { owner: { login: item.headOwner } } },
          }));
          if (params.head) {
            const [owner, ref] = params.head.split(':');
            data = data.filter(pull => pull.head.repo.owner.login === owner && pull.head.ref === ref);
          }
          return { data };
        },
        get: async params => {
          assert.equal(params.pull_number, pull);
          const sha = heads[Math.min(getCalls, heads.length - 1)];
          getCalls += 1;
          return { data: { number: pull, head: { sha } } };
        },
        listReviews: async params => {
          assert.equal(params.pull_number, pull);
          return { data: reviews };
        },
        dismissReview: async params => {
          assert.equal(params.pull_number, pull);
          dismissed.push(params);
          return { data: {} };
        },
      },
    },
    paginate: async (method, params) => (await method(params)).data,
  };
  const context = mode === 'workflow_run'
    ? {
        repo: { owner: 'JeensLab', repo: 'AI-Companion' },
        payload: {
          workflow_run: {
            conclusion: 'success',
            head_repository: { owner: { login: 'JeensLab' } },
            head_branch: branch,
            head_sha: HEAD_B,
            pull_requests: [],
          },
        },
      }
    : {
        repo: { owner: 'JeensLab', repo: 'AI-Companion' },
        payload: { inputs: { pull: String(pull) } },
      };
  const core = {
    info: () => {},
    warning: message => warnings.push(String(message)),
  };
  const run = new AsyncFunction('github', 'context', 'core', workflowScript());
  await run(github, context, core);
  return { dismissed, warnings, getCalls };
}

function review(id, login, state, commit, submittedAt, authorAssociation = 'COLLABORATOR') {
  return { id, user: { login }, state, commit_id: commit, submitted_at: submittedAt, author_association: authorAssociation };
}

for (const mode of ['workflow_run', 'workflow_dispatch']) {
  test(`${mode}: an approval of an older commit does not lift changes requested on the current head`, async () => {
    const result = await runWorkflow({
      mode,
      reviews: [
        review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_B, T1),
        review(102, 'mnimar', 'APPROVED', HEAD_A, T2),
      ],
    });
    assert.deepEqual(result.dismissed, []);
  });

  test(`${mode}: an approval of the current head lifts an earlier changes requested`, async () => {
    const result = await runWorkflow({
      mode,
      reviews: [
        review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_B, T1),
        review(102, 'mnimar', 'APPROVED', HEAD_B, T2),
      ],
    });
    assert.deepEqual(result.dismissed.map(call => call.review_id), [101]);
    assert.equal(result.dismissed[0].owner, 'JeensLab');
    assert.equal(result.dismissed[0].repo, 'AI-Companion');
    assert.match(result.dismissed[0].message, /mnimar/);
  });

  test(`${mode}: a changes requested left after the approval keeps blocking`, async () => {
    const result = await runWorkflow({
      mode,
      reviews: [
        review(101, 'mnimar', 'APPROVED', HEAD_B, T1),
        review(102, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_B, T2),
      ],
    });
    assert.deepEqual(result.dismissed, []);
  });

  test(`${mode}: an approval by someone outside the team does not lift a block`, async () => {
    for (const association of ['NONE', 'CONTRIBUTOR', 'FIRST_TIME_CONTRIBUTOR']) {
      const result = await runWorkflow({
        mode,
        reviews: [
          review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_B, T1),
          review(102, 'outsider', 'APPROVED', HEAD_B, T2, association),
        ],
      });
      assert.deepEqual(result.dismissed, [], association);
    }
  });

  test(`${mode}: a new commit during the run stops the dismissal`, async () => {
    const result = await runWorkflow({
      mode,
      heads: [HEAD_B, HEAD_C],
      reviews: [
        review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_B, T1),
        review(102, 'mnimar', 'APPROVED', HEAD_B, T2),
      ],
    });
    assert.deepEqual(result.dismissed, []);
    assert.equal(result.getCalls, 2);
    assert.ok(result.warnings.some(message => /new commits arrived/.test(message)));
  });

  test(`${mode}: one approval lifts all earlier blocks`, async () => {
    const result = await runWorkflow({
      mode,
      reviews: [
        review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_B, T1),
        review(102, 'de-flandres', 'CHANGES_REQUESTED', HEAD_B, T2),
        review(103, 'mnimar', 'APPROVED', HEAD_B, T3),
      ],
    });
    assert.deepEqual(result.dismissed.map(call => call.review_id), [101, 102]);
  });

  test(`${mode}: an older changes requested is lifted by an approval of the current head`, async () => {
    const result = await runWorkflow({
      mode,
      reviews: [
        review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_A, T1),
        review(102, 'mnimar', 'APPROVED', HEAD_B, T2),
      ],
    });
    assert.deepEqual(result.dismissed.map(call => call.review_id), [101]);
  });

  test(`${mode}: only the latest verdict of a reviewer and team approvals count`, async () => {
    const result = await runWorkflow({
      mode,
      reviews: [
        review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_A, T1),
        review(102, 'Oleg-Soroko', 'APPROVED', HEAD_B, T2),
        review(103, 'mnimar', 'COMMENTED', HEAD_B, T3),
        review(104, 'de-flandres', 'APPROVED', HEAD_B, T4, 'CONTRIBUTOR'),
      ],
    });
    assert.deepEqual(result.dismissed, []);
  });
}

test('workflow_run: finds a fork pull request by head SHA when head_repository is the base repository', async () => {
  const result = await runWorkflow({
    mode: 'workflow_run',
    reviews: [
      review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_B, T1),
      review(102, 'mnimar', 'APPROVED', HEAD_B, T2),
    ],
  });
  assert.deepEqual(result.dismissed.map(call => call.review_id), [101]);
});

test('workflow_run: only the open pull request with the reviewed head SHA is processed', async () => {
  const result = await runWorkflow({
    mode: 'workflow_run',
    openPulls: [
      { number: 700, headSha: HEAD_A, headOwner: 'Oleg-Soroko', headBranch: 'other-branch' },
      { number: 529, headSha: HEAD_B, headOwner: 'mnimar', headBranch: 'fix/187-second-way-up' },
    ],
    reviews: [
      review(101, 'Oleg-Soroko', 'CHANGES_REQUESTED', HEAD_B, T1),
      review(102, 'mnimar', 'APPROVED', HEAD_B, T2),
    ],
  });
  assert.deepEqual(result.dismissed.map(call => call.review_id), [101]);
});

test('workflow_run: no open pull request with the reviewed head SHA is not an error', async () => {
  const result = await runWorkflow({
    mode: 'workflow_run',
    openPulls: [],
  });
  assert.deepEqual(result.dismissed, []);
  assert.equal(result.getCalls, 0);
  assert.ok(result.warnings.some(message => /No open pull request/.test(message)));
});
