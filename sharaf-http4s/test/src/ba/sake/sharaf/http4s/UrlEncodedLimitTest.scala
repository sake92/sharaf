package ba.sake.sharaf.http4s

import ba.sake.sharaf.handlers.AbstractUrlEncodedLimitTest

class UrlEncodedLimitTest extends AbstractUrlEncodedLimitTest with Http4sServerFixture {
  override protected def limitsQueryParams: Boolean = false
}
