const assert = require('assert/strict');
const fs = require('fs');
function load(root, file, mocks) {
  const babel = require(root + '/node_modules/@babel/core');
  const source = fs.readFileSync(root + '/' + file, 'utf8');
  const code = babel.transformSync(source, {babelrc: false, configFile: false, plugins: [
    '@babel/plugin-transform-react-jsx', '@babel/plugin-transform-modules-commonjs',
  ]}).code;
  const mod = {exports: {}};
  new Function('require', 'exports', 'module', code)(mocks, mod.exports, mod);
  return mod.exports.default;
}
async function checkReport(root, base) {
  const React = require(root + '/node_modules/react');
  const renderer = require(root + '/node_modules/react-test-renderer');
  const {act} = renderer;
  const state = React.createContext({});
  const dispatch = React.createContext(() => {});
  const pending = [], globalLoading = [];
  const request = kind => (...args) => new Promise(resolve => pending.push({kind, args, resolve}));
  const ui = {MyView: 'div', CommonWebBox: 'box', SimpleText: 'text', CommonButton: 'button',
    EqualTwoTextInputs: 'div', PhoneView: 'div', BigBoldBlueTextInline: 'text',
    MyViewWithRef: React.forwardRef((props, ref) => React.createElement('div', {...props, ref}))};
  const table = () => React.createElement('table');
  const Report = load(root, base + '/reports/karname/Karname.jsx', name => {
    if (name === 'react') return React;
    if (name === '@/styles') return ui;
    if (name === '../../Context.jsx') return {quizContext: state, dispatchQuizContext: dispatch};
    if (name === '../../utility') return {getKarname: request('report'), fetchStudentAnswerSheet: request('answers')};
    if (/myQuizzes\/irysc\/components\/utility/.test(name)) return {getMyAnswerSheet: request('answers')};
    if (/CommonDataTable/.test(name)) return table;
    if (/AnswerSheet.jsx$/.test(name)) return props => React.createElement('sheet', props);
    if (/TableStructure/.test(name)) return new Proxy({}, {get: () => []});
    if (name === 'jspdf') return {jsPDF: class {}};
    if (name === 'html-to-image') return {toPng: async () => ''};
    if (name === 'victory-native') return new Proxy({}, {get: () => 'chart'});
    if (/services\/utility/.test(name)) return {getDevice: () => 'Web', showError: () => {}};
    if (/api\/utility/.test(name)) return {BASE_SITE_NAME: '/'};
    if (/style(\.js)?$/.test(name)) return {styleCard100Percent: {}};
    if (/translator\/common/.test(name)) return {};
    if (/StudentCard|CopyBox/.test(name)) return () => null;
    throw Error('Unhandled report import ' + name);
  });
  let value = {selectedQuiz: {id: 'exam', generalMode: 'irysc'}, selectedStudentId: 'A'};
  const props = {token: 'test', user: {accesses: ['student']}, setLoading: x => globalLoading.push(x), setMode: () => {}};
  const render = () => React.createElement(state.Provider, {value}, React.createElement(dispatch.Provider, {value: () => {}}, React.createElement(Report, props)));
  let tree;
  await act(async () => { tree = renderer.create(render()); });
  assert.deepEqual(pending.map(x => x.kind), ['report']);
  const report = quizName => ({quizName, lessons: [], subjects: [], conditions: [], rank: {taraz: 1}, student: {id: 'A'}});
  await act(async () => pending[0].resolve(report('first')));
  assert(tree.root.findAllByType('box').some(x => String(x.props.header).includes('first')));
  assert.equal(pending.length, 1, 'report summary must not fetch an answer sheet');
  const answerButton = () => tree.root.findAllByType('button').find(x => x.props.title === 'نمایش پاسخ‌برگ +');
  await act(async () => answerButton().props.onPress());
  assert.equal(pending[1].kind, 'answers');
  assert(tree.root.findAllByType('box').some(x => String(x.props.header).includes('first')), 'summary remains visible during answer loading');
  await act(async () => pending[1].resolve([{type: 'test', studentAns: 1}]));
  assert.equal(tree.root.findByType('sheet').props.answer_sheet.length, 1);
  await act(async () => tree.root.findAllByType('button').find(x => x.props.title === 'بستن پاسخ‌برگ −').props.onPress());
  assert.equal(tree.root.findAllByType('sheet').length, 0, 'answer sheets collapse inline');
  await act(async () => answerButton().props.onPress());
  assert.equal(tree.root.findAllByType('sheet').length, 1);
  assert.equal(pending.length, 2, 'reopening loaded answers must reuse the response');
  await act(async () => { value = {...value, selectedStudentId: 'B'}; tree.update(render()); });
  const forB = pending[pending.length - 1];
  await act(async () => { value = {...value, selectedStudentId: 'C'}; tree.update(render()); });
  const forC = pending[pending.length - 1];
  await act(async () => forC.resolve(report('current')));
  await act(async () => forB.resolve(report('stale')));
  assert(tree.root.findAllByType('box').some(x => String(x.props.header).includes('current')));
  assert(!tree.root.findAllByType('box').some(x => String(x.props.header).includes('stale')));
  assert.equal(tree.root.findAllByType('sheet').length, 0, 'old student answers must disappear');
  await act(async () => answerButton().props.onPress());
  await act(async () => pending[pending.length - 1].resolve(null));
  assert(tree.root.findAllByType('box').some(x => String(x.props.header).includes('current')));
  const retry = tree.root.findAllByType('button').find(x => x.props.title === 'تلاش دوباره برای دریافت پاسخ‌برگ');
  assert(retry, 'answer errors must be retryable without hiding the report');
  await act(async () => retry.props.onPress());
  await act(async () => pending[pending.length - 1].resolve([]));
  assert.equal(tree.root.findByType('sheet').props.answer_sheet.length, 0);
  assert.deepEqual(globalLoading, [], 'reads must not trigger the global overlay');
  await act(async () => tree.unmount());
  console.log('PASS report first, deferred answers, retry, stale-student guards: ' + root);
}
async function checkParticipants(root, base) {
  const React = require(root + '/node_modules/react');
  const renderer = require(root + '/node_modules/react-test-renderer');
  const {act} = renderer;
  const state = React.createContext({});
  const dispatch = React.createContext(() => {});
  const pending = [], updates = [];
  let content, localState, localDispatch;
  const Content = props => {
    content = props;
    localState = React.useContext(state);
    localDispatch = React.useContext(dispatch);
    return React.createElement('content');
  };
  const fields = [{name: 'id', selector: row => row.id}];
  const Page = load(root, base + '/students/PagedParticipants.jsx', name => {
    if (name === 'react') return React;
    if (name === '@/styles') return {MyView: 'div', SimpleText: 'text', CommonButton: 'button'};
    if (/Pagination.jsx/.test(name)) return props => React.createElement('pagination', props);
    if (name === '@/api/utility') return {generalRequest: (url, method, data, key) => new Promise(resolve => pending.push({url, key, resolve}))};
    if (name === '@/api/apiRoutes') return {routes: {getParticipants: 'participants/', participantPurchases: 'purchases/'}};
    if (name === '../Context.jsx') return {quizContext: state, dispatchQuizContext: dispatch};
    if (name === './tableStructure') return {__esModule: true, default: fields, columnsForTashtihi: fields, columnsForQRTashtihi: fields};
    throw Error('Unhandled participant import ' + name);
  });
  const value = {selectedQuiz: {id: 'exam', generalMode: 'irysc'}};
  let tree;
  await act(async () => {
    tree = renderer.create(React.createElement(state.Provider, {value},
      React.createElement(dispatch.Provider, {value: update => updates.push(update)}, React.createElement(Page, {token: 'test', component: Content}))));
  });
  assert.equal(pending.length, 1);
  assert.equal(pending[0].url, 'participants/irysc/exam?pageIndex=1&pageSize=20');
  await act(async () => tree.root.findByType('pagination').props.setPageIndex(2));
  await act(async () => pending[1].resolve({rows: [{id: 'page2'}], total: 25}));
  await act(async () => pending[0].resolve({rows: [{id: 'stale'}], total: 25}));
  assert.equal(localState.selectedQuiz.students[0].id, 'page2');
  await act(async () => content.onRateFilter(true));
  assert(pending[pending.length - 1].url.endsWith('pageIndex=1&pageSize=20&justRated=true'));
  await act(async () => pending[pending.length - 1].resolve({rows: [{id: 'rated'}], total: 1, registered: 25}));
  assert.equal(localState.selectedQuiz.studentsCount, 25, 'filtered pages must retain the overall registration count');
  await act(async () => localDispatch({selectedQuiz: {...localState.selectedQuiz, students: []}, needUpdate: true}));
  assert(pending[pending.length - 1].url.includes('pageIndex=1'));
  assert(!Object.hasOwn(updates[updates.length - 1].selectedQuiz, 'students'), 'page rows must not enter the exam list');
  assert.equal(updates[updates.length - 1].selectedQuiz.studentsCount, 25);
  await act(async () => pending[pending.length - 1].resolve({rows: [{id: 'fresh'}], total: 1}));
  assert(!pending.some(x => x.url.startsWith('purchases/')), 'chart data must remain deferred');
  await act(async () => content.onStatsChange(true));
  assert.equal(pending[pending.length - 1].url, 'purchases/irysc/exam');
  await act(async () => pending[pending.length - 1].resolve([{paid: 100, registerAt: 'date'}]));
  assert.equal(content.purchaseStats.length, 1);
  const savedDocument = global.document;
  const savedWindow = global.window;
  let downloaded = false;
  global.document = {createElement: () => ({click: () => {downloaded = true;}})};
  global.window = {Blob: global.Blob};
  try {
    await act(async () => tree.root.findAllByType('button').find(x => x.props.title === 'دریافت خروجی همه شرکت‌کنندگان').props.onPress());
    const request = pending[pending.length - 1];
    assert.equal(request.url, 'participants/irysc/exam', 'full data is fetched only for explicit export');
    assert.equal(request.key, 'students');
    await act(async () => request.resolve([{id: 'export'}]));
    assert(downloaded);
  } finally { global.document = savedDocument; global.window = savedWindow; }
  await act(async () => tree.unmount());
  console.log('PASS bounded pages, late responses, mutation refresh, deferred chart/export: ' + root);
}
async function checkQuestions(root, base) {
  const React = require(root + '/node_modules/react');
  const {act, create} = require(root + '/node_modules/react-test-renderer');
  const state = React.createContext({}), dispatch = React.createContext(() => {});
  const pending = [], updates = [], globalLoading = [];
  const Questions = load(root, base + '/questions/Questions.jsx', name => {
    if (name === 'react') return React;
    if (name === '@/styles') return {MyView: 'div', SimpleText: 'text', CommonButton: 'button', CommonWebBox: 'box'};
    if (name === '../Context.jsx') return {quizContext: state, dispatchQuizContext: dispatch};
    if (name === '../utility') return {getQuestions: (...args) => new Promise(resolve => pending.push({args, resolve})), changeQuestionsArrangeInQuiz: () => {}};
    if (name.includes('ExcelComma')) return 'editor';
    if (name === './Card.jsx') return 'card';
    if (name === './Edit.jsx' || name.includes('ConfirmationBatchOpPane')) return 'popup';
    if (name.includes('apiRoutes')) return {routes: {}};
    if (name.includes('api/utility')) return {BASE_SITE_NAME: '/'};
    if (name.includes('translator') || name.includes('services/utility')) return {};
    throw Error('Unhandled questions import ' + name);
  });
  let value = {selectedQuiz: {id: 'A', generalMode: 'irysc'}, selectedIds: []};
  const onDispatch = update => updates.push(update);
  const render = () => React.createElement(state.Provider, {value}, React.createElement(dispatch.Provider, {value: onDispatch},
    React.createElement(Questions, {token: 'test', setLoading: x => globalLoading.push(x)})));
  let tree;
  await act(async () => { tree = create(render()); });
  assert.equal(pending.length, 1);
  assert.equal(tree.root.findAllByType('editor').length, 0, 'editing must wait for questions');
  await act(async () => { value = {...value, selectedQuiz: {...value.selectedQuiz, title: 'updated'}}; tree.update(render()); });
  assert.equal(pending.length, 1, 'metadata renders must not restart the same read');
  await act(async () => pending[0].resolve(null));
  await act(async () => tree.root.findByType('button').props.onPress());
  assert.equal(pending.length, 2);
  await act(async () => { value = {...value, selectedQuiz: {id: 'B', generalMode: 'irysc'}}; tree.update(render()); });
  await act(async () => pending[1].resolve([{id: 'stale'}]));
  assert.equal(updates.length, 0, 'old exam questions must be ignored');
  await act(async () => pending[2].resolve([]));
  assert.equal(updates[0].selectedQuiz.id, 'B');
  assert.deepEqual(globalLoading, []);
  await act(async () => tree.unmount());
  console.log('PASS question load guard, retries, stable scope, stale responses: ' + root);
}
async function checkReportList(root, base) {
  const React = require(root + '/node_modules/react');
  const {act, create} = require(root + '/node_modules/react-test-renderer');
  const state = React.createContext({}), dispatch = React.createContext(() => {});
  const pending = [], updates = [], globalLoading = [];
  const fetchReport = (loading, quiz, onDispatch, selected) => {
    loading(true);
    return new Promise(resolve => pending.push({resolve: () => {
      loading(false);
      onDispatch({selectedQuiz: {...quiz, cityReport: []}});
      selected('city');
      resolve();
    }}));
  };
  const List = load(root, base + '/reports/list/List.jsx', name => {
    if (name === 'react') return React;
    if (name === '@/styles') return {MyView: 'div', SimpleText: 'text', CommonButton: 'button', CommonWebBox: 'box', PhoneView: 'div'};
    if (name === '../../Context.jsx') return {quizContext: state, dispatchQuizContext: dispatch};
    if (name === './utility') return new Proxy({}, {get: () => fetchReport});
    if (name.includes('JustBottomBorderSelect')) return 'select';
    if (name === './keyVals') return {typeOfReportKeyVals: [], typeOfReportKeyValsSchoolAccess: [], typeOfReportBeforeFinishKeyVals: []};
    if (name.includes('translator')) return {};
    return () => null;
  });
  let value = {selectedQuiz: {id: 'A', generalMode: 'irysc'}};
  const onDispatch = update => updates.push(update);
  const render = () => React.createElement(state.Provider, {value}, React.createElement(dispatch.Provider, {value: onDispatch},
    React.createElement(List, {token: 'test', setLoading: x => globalLoading.push(x)})));
  let tree;
  await act(async () => { tree = create(render()); });
  assert.equal(pending.length, 0, 'reports must wait for an explicit selection');
  await act(async () => tree.root.findByType('select').props.setter('cityReport'));
  await act(async () => tree.root.findByType('button').props.onPress());
  assert(tree.root.findAllByType('text').some(x => x.props.text === 'در حال دریافت گزارش...'));
  await act(async () => { value = {selectedQuiz: {id: 'B', generalMode: 'irysc'}}; tree.update(render()); });
  await act(async () => pending[0].resolve());
  assert.equal(updates.length, 0, 'a report from the previous exam must be ignored');
  await act(async () => tree.root.findByType('button').props.onPress());
  await act(async () => pending[1].resolve());
  assert.equal(updates[0].selectedQuiz.id, 'B');
  assert.deepEqual(globalLoading, []);
  await act(async () => tree.unmount());
  console.log('PASS deferred report selection, local loading, stale responses: ' + root);
}
(async () => {
  for (const [root, base] of [['/var/www/gachesefid/student_panel', 'src/basic/quiz'], ['/var/www/admin_gach_ui/gach_ui', 'src/screens/panel/quiz/components']]) {
    await checkReport(root, base);
    await checkParticipants(root, base);
    await checkQuestions(root, base);
    await checkReportList(root, base);
  }
})().catch(error => { console.error(error); process.exitCode = 1; });
