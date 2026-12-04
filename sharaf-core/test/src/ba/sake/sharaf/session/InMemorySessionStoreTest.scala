package ba.sake.sharaf.session

import java.time.Duration

class InMemorySessionStoreTest extends munit.FunSuite:

  test("load returns a session that has not timed out"):
    val store = InMemorySessionStore(SessionConfig.default)
    val session = store.create()
    assertEquals(store.load(session.id).map(_.id), Some(session.id))

  test("session expires once its idle age reaches maxAge"):
    val store = InMemorySessionStore(SessionConfig.default.withMaxAge(Some(Duration.ZERO)))
    val session = store.create()
    assertEquals(store.load(session.id), None)

  test("session expires once its age reaches absoluteTimeout"):
    val store = InMemorySessionStore(
      SessionConfig.default.withMaxAge(None).withAbsoluteTimeout(Some(Duration.ZERO))
    )
    val session = store.create()
    assertEquals(store.load(session.id), None)
