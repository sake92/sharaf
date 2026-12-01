package ba.sake.sharaf.pac4j

import ba.sake.sharaf.*

/** Body mandated by pac4j-testkit for `/protected` and `/protected/admin`: the authenticated profile id, read the way
  * application code reads it.
  */
def profileIdResponse: Response[String] =
  Response.withBody(SecurityService.currentUser.map(_.getId).getOrElse(""))
