const fs = require('fs');
const assert = require('assert/strict');
function load(root, file, mocks) {
  const babel = require(root + '/node_modules/@babel/core');
  const code = babel.transformSync(fs.readFileSync(root + '/' + file, 'utf8'), {babelrc: false, configFile: false,
    plugins: ['@babel/plugin-transform-react-jsx', '@babel/plugin-transform-modules-commonjs']}).code;
  const mod = {exports: {}};
  new Function('require', 'exports', 'module', code)(mocks, mod.exports, mod);
  return mod.exports.default;
}
async function check(root, base) {
  const React = require(root + '/node_modules/react');
  const renderer = require(root + '/node_modules/react-test-renderer');
  const {act} = renderer;
  const theme = {colors: {base_500: '#666', background: {modal: '#fff'}, text: {base: '#222'}}};
  const ui = new Proxy({}, {get: (_, name) => name});
  let submissions = 0, reject = false;
  const loading = [], added = [], modes = [];
  const Create = load(root, base + '/ticket/components/Create.jsx', name => {
    if (name === 'react') return React;
    if (name === 'styled-components') return {useTheme: () => theme};
    if (name === '@/styles') return ui;
    if (name.includes('CommonTextInput')) return {CommonTextInput: 'input'};
    if (name.includes('JustBottomBorderSelect')) return {default: 'select', __esModule: true};
    if (name.includes('show/utility')) return {submit: async () => { submissions++; if (reject) throw Error('network'); return {id: 'T'}; }, finalize: async () => ({id: 'T'}), addFile: async () => 'file'};
    if (name.includes('services/utility')) return {changeText: (x, fn) => fn(x), showError: () => {}};
    if (name === 'use-file-picker') return {useFilePicker: () => [() => {}, {filesContent: [], remove: () => {}}]};
    if (name.includes('keyVals')) return {priorityKeyVals: [{id: 'low'}], sectionKeyVals: [{id: 'technical'}]};
    if (name.includes('api/')) return {};
    if (name.includes('fortawesome')) return {};
    if (name.includes('translator') || name.includes('translate')) return new Proxy({}, {get: (_, key) => key});
    return {default: () => null, __esModule: true};
  });
  let tree;
  await act(async () => {tree = renderer.create(React.createElement(Create, {user: {user: {}}, token: 'token', setLoading: x => loading.push(x), addTicket: x => added.push(x), setMode: x => modes.push(x)}));});
  const send = () => tree.root.findByType('CommonButton').props.onPress();
  await act(async () => send());
  assert.equal(submissions, 0);
  assert.equal(tree.root.findAllByType('ErrorText').length, 4);
  await act(async () => {
    const inputs = tree.root.findAllByType('input');
    inputs[0].props.onChangeText('عنوان'); inputs[1].props.onChangeText('توضیح');
    const selects = tree.root.findAllByType('select');
    selects[0].props.setter('low'); selects[1].props.setter('technical');
  });
  await act(async () => send());
  assert.equal(submissions, 1); assert.equal(added[0].id, 'T'); assert.equal(modes[0], 'list');
  assert.equal(loading.at(-1), false);
  reject = true;
  await act(async () => send());
  assert.equal(loading.at(-1), false, 'failed submissions always release loading');
  await act(async () => tree.unmount());
  const saves = []; let pending;
  const Rating = load(root, 'src/screens/studentPanel/myQuizzes/irysc/components/InlineQuizRating.jsx', name => {
    if (name === 'react') return React;
    if (name === 'react-native') return {Pressable: 'star', Text: 'text'};
    if (name === 'styled-components') return {useTheme: () => theme};
    if (name === '@/styles') return ui;
    if (name.includes('api/utility')) return {generalRequest: () => new Promise(resolve => {pending = resolve;})};
    if (name.includes('apiRoutes')) return {routes: {rateQuiz: '/rate/'}};
    return {showError: () => {}, showSuccess: () => {}};
  });
  await act(async () => {tree = renderer.create(React.createElement(Rating, {quiz: {id: 'E', generalMode: 'irysc', stdRate: 2}, onSaved: x => saves.push(x)}));});
  const star = tree.root.findAllByType('star')[3];
  let save;
  await act(async () => {save = star.props.onPress();});
  assert(tree.root.findAllByType('star').every(x => x.props.disabled));
  await act(async () => {pending(4.2); await save;});
  assert.equal(saves[0].stdRate, 4); assert.equal(saves[0].rate, 4.2);
  await act(async () => tree.unmount());
  console.log('PASS ticket field validation, submit success/failure cleanup, inline rating: ' + root);
}
(async () => {
 await check('/var/www/gachesefid/student_panel', 'src/basic');
 await check('/var/www/admin_gach_ui/gach_ui', 'src/screens/panel');
})().catch(err => {console.error(err); process.exitCode = 1;});
