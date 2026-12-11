// mongosh "$MONGO_URI" --file migrations/exams/001-separate-exams.js
// Dry-run unless EXAM_MIGRATION_APPLY=1. Stop the application before applying.
const attemptFields = ['answers', 'start_at', 'finish_at', 'answers_revision', 'last_answer_request',
  'answer_sheet', 'answer_sheet_after_correction', 'last_answer_question_id', 'last_answer_kind'];
const resultFields = ['lessons', 'subjects'];
const feedbackFields = ['rate', 'rate_at'];
const reportFields = ['ranking_list', 'report_status', 'general_stat', 'question_stat', 'last_build_at', 'last_finished_at'];
const sources = {open: 'open_quiz', irysc: 'irysc_quiz'};
const version = 'migration-v1';
const own = (doc, key) => Object.prototype.hasOwnProperty.call(doc, key);
const select = (doc, fields) => Object.fromEntries(fields.filter(key => own(doc, key)).map(key => [key, doc[key]]));
function canonical(value) {
  const plain = JSON.parse(EJSON.stringify(value, {relaxed: false}));
  function sorted(v) {
    if (Array.isArray(v)) return v.map(sorted);
    // mongosh promotes BSON doubles to JS numbers on reads; canonical EJSON then
    // represents integral values as Int32. Compare their exact numeric value.
    if (v && typeof v === 'object' && Object.keys(v).length === 1 && own(v, '$numberDouble')) {
      const number = Number(v.$numberDouble);
      if (Number.isInteger(number) && number >= -2147483648 && number <= 2147483647)
        return {$numberInt: String(number)};
    }
    if (v && typeof v === 'object') return Object.fromEntries(Object.keys(v).sort().map(k => [k, sorted(v[k])]));
    return v;
  }
  return JSON.stringify(sorted(plain));
}
function mergeFields(target, values, identity) {
  for (const [field, value] of Object.entries(values)) {
    if (own(target, field) && canonical(target[field]) !== canonical(value))
      throw Error('Conflicting historical result field: ' + identity + '/' + field);
    target[field] = value;
  }
}

function reportData(original) {
  const report = select(original, reportFields);
  if (report.general_stat != null) {
    report.general_stat = {...report.general_stat};
    for (const group of ['lessons', 'subjects']) if (report.general_stat[group] != null) {
      report.general_stat[group] = report.general_stat[group].map(row => {
        const stat = {...row};
        for (const field of ['avg', 'min', 'max']) if (typeof stat[field] === 'number')
          stat[field] = EJSON.deserialize({$numberDouble: String(stat[field])}, {relaxed: false});
        return stat;
      });
    }
  }
  if (report.ranking_list != null) report.ranking_list = report.ranking_list.map(row => {
    const ranking = {...row};
    if (own(ranking, '_id')) {
      if (own(ranking, 'user_id') && canonical(ranking._id) !== canonical(ranking.user_id))
        throw Error('Conflicting ranking user identity: ' + original._id);
      ranking.user_id = ranking._id;
      delete ranking._id;
    }
    return ranking;
  });
  return report;
}

function ensureQueryIndexes(database) {
  // Roster joins match an exam, then retain registration insertion order.
  database.exam_registrations.createIndex({exam_type: 1, exam_id: 1, _id: 1});
  // Recent-registration counts and purchase reports filter by exam type and time.
  database.exam_registrations.createIndex({exam_type: 1, register_at: 1});
  // Publication and cleanup select whole result generations without a user filter.
  database.exam_student_results.createIndex({exam_type: 1, exam_id: 1, version: 1});
  // The rating-only partial unique index cannot cover deletion of all feedback kinds.
  database.exam_feedback.createIndex({exam_type: 1, exam_id: 1, user_id: 1});
}

function migrateExams(database, options = {}) {
  const apply = options.apply === true;
  const marker = database.exam_migration.findOne({_id: 'separation_v1'});
  if (marker && marker.schema !== 4)
    throw Error('Incompatible exam migration schema. Prepare a migration from that schema or restore the pre-cutover backup before applying.');
  if (apply && !options.writesStopped) throw Error('Stop the application and set EXAM_WRITES_STOPPED=1.');
  if (marker && marker.status === 'complete' && !options.verify) {
    if (apply) ensureQueryIndexes(database);
    return {status: 'already_complete'};
  }
  const plans = [];
  // Preflight every source before changing anything.
  for (const [type, source] of Object.entries(sources)) {
    const seen = new Set();
    for (const live of database.getCollection(source).find().toArray()) {
      const backup = database.getCollection('exam_backup_' + type + '_v1').findOne({_id: live._id});
      const original = backup || live;
      if (backup && !own(live, 'report_version') && canonical(backup) !== canonical(live))
        throw Error('Source changed since backup: ' + type + '/' + live._id);
      for (const student of original.students || []) {
        if (!student || student._id == null) throw Error('Student identity missing: ' + type + '/' + live._id);
        for (const field of ['exam_type', 'exam_id', 'user_id']) if (own(student, field))
          throw Error('Registration field conflicts with flattened identity: ' + type + '/' + live._id + '/' + field);
        const key = type + '/' + canonical(live._id) + '/' + canonical(student._id);
        if (seen.has(key)) throw Error('Duplicate registration: ' + key);
        seen.add(key);
      }
      const attempts = new Map(), results = new Map(), feedback = new Map();
      for (const student of original.students || []) {
        const user = canonical(student._id);
        attempts.set(user, {user: student._id, data: select(student, attemptFields)});
        results.set(user, {user: student._id, data: select(student, resultFields), source_ids: []});
        const rating = select(student, feedbackFields);
        if (Object.keys(rating).length) feedback.set(user, {user: student._id, data: rating});
      }
      plans.push({type, source, original, attempts, results, feedback, report: reportData(original)});
    }
  }
  const legacy = [];
  for (const row of database.regular_quiz_result.find().toArray()) {
    const matches = plans.filter(p => canonical(p.original._id) === canonical(row.quiz_id));
    if (matches.length > 1) throw Error('Ambiguous legacy quiz result: ' + row._id);
    if (matches.length === 1) {
      const plan = matches[0];
      if (row.user_id == null) throw Error('Historical result user identity missing: ' + row._id);
      const backup = database.exam_backup_results_v1.findOne({_id: row._id});
      if (backup && canonical(backup) !== canonical(row)) throw Error('Historical source changed since backup: ' + row._id);
      const user = canonical(row.user_id), identity = plan.type + '/' + row.quiz_id + '/' + row.user_id;
      const result = plan.results.get(user) || {user: row.user_id, data: {}, source_ids: []};
      const data = {...row};
      for (const field of ['_id', 'quiz_id', 'user_id']) delete data[field];
      const attempt = select(data, attemptFields);
      if (own(data, 'student_answers')) {
        mergeFields(attempt, {answers: data.student_answers}, identity);
        delete data.student_answers;
      }
      for (const [fields, destination, values] of [[attemptFields, plan.attempts, attempt],
        [feedbackFields, plan.feedback, select(data, feedbackFields)]]) {
        if (Object.keys(values).length) {
          const record = destination.get(user) || {user: row.user_id, data: {}};
          mergeFields(record.data, values, identity);
          destination.set(user, record);
        }
        for (const field of fields) delete data[field];
      }
      mergeFields(result.data, data, identity);
      result.source_ids.push(row._id);
      plan.results.set(user, result);
      legacy.push(row);
    }
  }
  if (!apply && !options.verify) return {status: 'dry_run', exams: plans.length,
    registrations: plans.reduce((n, p) => n + (p.original.students || []).length, 0), legacyResults: legacy.length};
  function put(name, key, value) {
    const collection = database.getCollection(name);
    const existing = collection.findOne(key);
    if (existing) {
      const comparable = {...existing}; delete comparable._id;
      if (canonical(comparable) !== canonical(value)) throw Error('Conflicting target: ' + name + '/' + canonical(key));
    } else {
      if (!apply) throw Error('Missing target: ' + name + '/' + canonical(key));
      collection.insertOne(value);
    }
  }
  if (apply) {
    database.exam_migration.updateOne({_id: 'separation_v1'}, {$set: {status: 'running', schema: 4}}, {upsert: true});
    for (const name of ['exam_registrations', 'exam_attempts']) {
      database.getCollection(name).createIndex({exam_type: 1, exam_id: 1, user_id: 1}, {unique: true});
      database.getCollection(name).createIndex({user_id: 1, exam_type: 1, exam_id: 1});
    }
    database.exam_student_results.createIndex({exam_type: 1, exam_id: 1, user_id: 1, version: 1}, {unique: true});
    database.exam_reports.createIndex({exam_type: 1, exam_id: 1, version: 1}, {unique: true});
    database.exam_feedback.createIndex({exam_type: 1, exam_id: 1, user_id: 1, kind: 1},
      {unique: true, partialFilterExpression: {kind: 'rating'}});
    // Cleanup is part of the main apply step; real root-level ratings must be preserved.
    database.exam_feedback.deleteMany({exam_type: {$in: Object.keys(sources)}, kind: 'rating',
      rate: {$exists: false}, rate_at: {$exists: false},
      $expr: {$eq: ['$data', {$literal: {}}]}});
  }
  for (const row of legacy) {
    if (apply) database.exam_backup_results_v1.updateOne({_id: row._id}, {$setOnInsert: row}, {upsert: true});
    else if (canonical(database.exam_backup_results_v1.findOne({_id: row._id})) !== canonical(row))
      throw Error('Historical result backup verification failed: ' + row._id);
  }
  for (const {type, source, original, attempts, results, feedback, report} of plans) {
    // Keep the schema's double-valued statistics typed when mongosh promotes them to JS numbers.
    const backup = own(original, 'general_stat') ? {...original, general_stat: report.general_stat} : original;
    if (apply) database.getCollection('exam_backup_' + type + '_v1').updateOne({_id: original._id}, {$setOnInsert: backup}, {upsert: true});
    const students = original.students || [];
    for (const student of students) {
      const key = {exam_type: type, exam_id: original._id, user_id: student._id};
      const registration = {...student};
      for (const field of ['_id', 'last_answer_hash', ...attemptFields, ...resultFields, ...feedbackFields]) delete registration[field];
      put('exam_registrations', key, {...key, ...registration});
    }
    for (const [name, records, extra] of [['exam_attempts', attempts, {}],
      ['exam_student_results', results, {version}], ['exam_feedback', feedback, {kind: 'rating'}]]) {
      for (const record of records.values()) {
        const key = {exam_type: type, exam_id: original._id, user_id: record.user, ...extra};
        const value = name === 'exam_student_results' ? {...key, data: record.data} : {...key, ...record.data};
        if (record.source_ids && record.source_ids.length) value.source_ids = record.source_ids;
        put(name, key, value);
      }
    }
    const reportKey = {exam_type: type, exam_id: original._id, version};
    put('exam_reports', reportKey, {...reportKey, ...report});
    const metadata = {...original, report_version: version,
      registered: EJSON.deserialize({$numberInt: String(students.length)})}; delete metadata.students;
    for (const field of reportFields) delete metadata[field];
    const rates = students.map(s => Number(s.rate || 0)).filter(rate => rate > 0);
    if (rates.length || own(metadata, 'rate_count')) {
      metadata.rate_count = EJSON.deserialize({$numberInt: String(rates.length)});
      const average = rates.length ? Math.round(rates.reduce((a, b) => a + b, 0) / rates.length * 100) / 100 : 0;
      metadata.rate = EJSON.deserialize({$numberDouble: String(average)}, {relaxed: false});
    }
    if (apply) database.getCollection(source).replaceOne({_id: original._id}, metadata);
    else if (canonical(database.getCollection(source).findOne({_id: original._id})) !== canonical(metadata))
      throw Error('Metadata verification failed: ' + source + '/' + original._id);
    const targetCount = database.exam_registrations.countDocuments({exam_type: type, exam_id: original._id});
    if (targetCount !== students.length) throw Error('Registration count mismatch: ' + type + '/' + original._id);
    for (const [name, extra, expected] of [['exam_attempts', {}, attempts.size],
      ['exam_feedback', {kind: 'rating', $or: [{rate: {$exists: true}}, {rate_at: {$exists: true}}]}, feedback.size],
      ['exam_student_results', {version}, results.size]]) {
      if (database.getCollection(name).countDocuments({exam_type: type, exam_id: original._id, ...extra}) !== expected)
        throw Error('Target count mismatch: ' + name + '/' + original._id);
    }
  }
  if (apply) {
    // A second read-only pass verifies stored data, metadata, counts, and historical results.
    migrateExams(database, {verify: true});
    // Build query indexes only after copying and verification succeed. A failure leaves status running.
    ensureQueryIndexes(database);
    database.exam_migration.updateOne({_id: 'separation_v1'}, {$set: {status: 'complete', verified_at: new Date()}});
  }
  return {status: apply ? 'complete' : 'verified', exams: plans.length, legacyResults: legacy.length};
}

if (typeof module !== 'undefined') module.exports = {migrateExams};
if (typeof db !== 'undefined' && typeof process !== 'undefined' && process.env.EXAM_MIGRATION_LIBRARY !== '1') {
  printjson(migrateExams(db, {apply: process.env.EXAM_MIGRATION_APPLY === '1',
    verify: process.env.EXAM_MIGRATION_VERIFY === '1', writesStopped: process.env.EXAM_WRITES_STOPPED === '1'}));
}
