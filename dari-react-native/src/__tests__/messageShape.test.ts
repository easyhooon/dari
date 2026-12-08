import { inferMessage, inferScript, type InferredMessage } from '../messageShape';
// Shared with dari-flutter so both packages read messages alike.
import fixtures from '../../../dari-flutter/test/fixtures/message_shapes.json';

type Fixture = { name: string; expect: unknown };

const describeMessage = (m: InferredMessage | null) =>
  m === null
    ? null
    : m.kind === 'response'
    ? { kind: m.kind, requestId: m.requestId, data: m.data, isSuccess: m.isSuccess }
    : {
        kind: m.kind,
        handlerName: m.handlerName,
        requestId: m.requestId,
        data: m.data,
        fireAndForget: m.fireAndForget,
      };

describe('inferMessage', () => {
  it.each(fixtures.messages as (Fixture & { message: string })[])('$name', f => {
    expect(describeMessage(inferMessage(f.message))).toEqual(f.expect);
  });
});

describe('inferScript', () => {
  it.each(fixtures.scripts as (Fixture & { script: string })[])('$name', f => {
    expect(describeMessage(inferScript(f.script))).toEqual(f.expect);
  });
});
