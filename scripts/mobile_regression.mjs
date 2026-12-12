import assert from 'node:assert/strict';
import { setTimeout as delay } from 'node:timers/promises';

const { chromium, webkit } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright');
const { NORTHLINE_TEST_URL: url, NORTHLINE_TEST_PASSWORD: password } = process.env;
const username = process.env.NORTHLINE_TEST_USERNAME || 'sunrise-admin';
assert(url && password, 'Set NORTHLINE_TEST_URL and NORTHLINE_TEST_PASSWORD for a seeded test instance.');

const pages = ['overview', 'inventory', 'receiving', 'shipping', 'connect',
  'analytics', 'activity', 'catalog', 'users', 'settings'];
const browsers = [
  ['Chromium', chromium, process.env.CHROMIUM_PATH],
  ['WebKit', webkit]
];
const screenSizes = [{width: 320, height: 568}, {width: 390, height: 844}, {width: 844, height: 390}];

async function checkWarehouseCaret(scope) {
  const result = await scope.evaluate(select => {
    const selected = select.selectedOptions[0];
    const original = selected.text;
    const height = select.getBoundingClientRect().height;
    selected.text = 'Warehouse with a long name that must stay on one line in the selector';
    const longHeight = select.getBoundingClientRect().height;
    const caret = getComputedStyle(select.parentElement, '::after');
    const result = {height, longHeight, position: caret.position, pointerEvents: caret.pointerEvents};
    selected.text = original;
    return result;
  });
  assert.equal(result.longHeight, result.height, 'Long warehouse names must not change selector height');
  assert.equal(result.position, 'absolute');
  assert.equal(result.pointerEvents, 'none');
}

async function signIn(page) {
  await page.goto(new URL('/login', url).href);
  if (await page.locator('#menuBtn').count()) return;
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(password);
  await page.getByRole('button', {name: 'Sign in'}).click();
  await page.locator('#warehouseScope option').first().waitFor({state: 'attached'});
}

async function checkLayout(page, label, expectNoTextFocus = true) {
  const layout = await page.evaluate(() => ({
    width: innerWidth,
    scrollWidth: document.documentElement.scrollWidth,
    focused: document.activeElement.matches('input, textarea, [contenteditable=true]'),
    clip: [...document.querySelectorAll('#content *')]
      .filter(element => element.getBoundingClientRect().right > innerWidth + 2 &&
        !element.closest('.table-scroll, .table-wrap, .flow-line'))
      .slice(0, 5).map(element => element.tagName + '.' + element.className)
  }));
  assert(layout.scrollWidth <= layout.width + 1, `${label} overflows: ${JSON.stringify(layout)}`);
  if (expectNoTextFocus) assert(!layout.focused, `${label} puts focus inside a text field`);
}

async function checkMobile(browser, name, viewport) {
  const context = await browser.newContext({ viewport, isMobile: true, hasTouch: true, reducedMotion: 'reduce' });
  const page = await context.newPage();
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.goto(new URL('/login', url).href);
  await checkLayout(page, name + ' sign-in');
  await signIn(page);

  const drawer = page.locator('#sidebar');
  const open = page.locator('#menuBtn');
  const close = page.locator('#menuClose');
  const scope = page.locator('#warehouseScope');
  const initialScope = await scope.inputValue();
  assert(initialScope, 'Fresh sessions should start in the home warehouse');
  const openMenu = async () => {
    await open.tap();
    assert.equal(await open.getAttribute('aria-expanded'), 'true');
    assert.equal(await page.evaluate(() => document.activeElement.id), 'menuClose');
    assert(await page.locator('main').evaluate(main => main.inert));
  };
  const closed = async () => {
    assert.equal(await open.getAttribute('aria-expanded'), 'false');
    assert.equal(await drawer.getAttribute('aria-modal'), null);
    assert(!(await page.locator('main').evaluate(main => main.inert)));
  };

  await openMenu();
  await checkWarehouseCaret(scope);
  await page.keyboard.press('Shift+Tab');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'warehouseScope');
  await page.keyboard.press('Tab');
  assert.equal(await page.evaluate(() => document.activeElement.id), 'menuClose');
  await scope.evaluate(select => select.scrollIntoView({block: 'end'}));
  assert(await scope.evaluate(select => {
    const {left, top, bottom} = select.getBoundingClientRect();
    return bottom <= innerHeight && document.elementFromPoint(left + 8, top + 8) === select;
  }), 'Warehouse scope must be reachable in the scrolled drawer');
  assert((await close.boundingBox()).y < 30, 'Close button must stay pinned');
  await close.tap();
  await closed();
  assert.equal(await page.evaluate(() => document.activeElement.id), 'menuBtn');

  await openMenu();
  await page.keyboard.press('Escape');
  await closed();
  await openMenu();
  await page.touchscreen.tap(viewport.width - 8, viewport.height / 2);
  await closed();

  await openMenu();
  const anotherWarehouse = await scope.locator('option').evaluateAll((options, home) =>
    options.find(option => option.value && option.value !== home)?.value, initialScope);
  assert(anotherWarehouse, 'The fixture must have at least two warehouses');
  await scope.selectOption(anotherWarehouse);
  await closed();
  assert(await page.locator('#warehouseReadOnly').evaluate(element => !element.hidden));
  await openMenu();
  await scope.selectOption('');
  await closed();
  assert(await page.locator('#warehouseReadOnly').evaluate(element => !element.hidden));
  await openMenu();
  await scope.selectOption(initialScope);
  await closed();
  assert(await page.locator('#warehouseReadOnly').evaluate(element => element.hidden));

  for (const theme of ['dark', 'light']) {
    if (theme === 'light') await page.locator('#themeToggle').tap();
    for (const target of pages) {
      await openMenu();
      await page.locator(`[data-page="${target}"]`).tap();
      await closed();
      if (target === 'inventory') {
        await page.locator('.inventory-filters select[name="locationId"] option').nth(1).waitFor({state: 'attached'});
      } else {
        await delay(100);
      }
      await checkLayout(page, `${name} ${viewport.width}x${viewport.height} ${theme} ${target}`);
    }
  }
  await openMenu();
  await page.locator('[data-page="overview"]').tap();
  await page.locator('#editOverviewHeader').tap();
  const message = page.locator('#overviewMessage');
  assert(await message.isVisible());
  assert.equal(await message.evaluate(field => getComputedStyle(field).fontSize), '16px');
  await page.locator('#closeOverviewEdit').tap();
  await page.locator('#accountButton').tap();
  await checkLayout(page, name + ' account');
  await openMenu();
  await page.locator('[data-page="connect"]').tap();
  await page.getByRole('button', {name: 'Manage outbound loads'}).tap();
  await checkLayout(page, name + ' scanner');
  await page.keyboard.type('NL:INBOUND');
  await page.keyboard.press('Enter');
  await page.getByText('Inbound mode selected.', {exact: true}).waitFor();
  await openMenu();
  await page.setViewportSize({width: 1000, height: 800});
  await page.waitForFunction(() => document.getElementById('menuBtn').getAttribute('aria-expanded') === 'false');
  await closed();
  assert.deepEqual(errors, []);
  await context.close();
}

for (const [name, engine, executablePath] of browsers) {
  const browser = await engine.launch({executablePath});
  try {
    for (const viewport of screenSizes) await checkMobile(browser, name, viewport);
    const page = await browser.newPage({viewport: {width: 1440, height: 900}});
    await signIn(page);
    assert(!(await page.locator('#menuBtn').isVisible()));
    assert(await page.locator('#sidebar').isVisible());
    await checkWarehouseCaret(page.locator('#warehouseScope'));
    for (const target of pages) {
      await page.locator(`[data-page="${target}"]`).click();
      await checkLayout(page, name + ' desktop ' + target, false);
    }
    await page.locator('[data-page="connect"]').click();
    assert(await page.evaluate(() => document.activeElement.closest('[aria-label="Scanner station"]') !== null));
    console.log(`${name}: phone portrait, phone landscape, both themes, and desktop passed.`);
  } finally {
    await browser.close();
  }
}
