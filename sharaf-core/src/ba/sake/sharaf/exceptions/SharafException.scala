package ba.sake.sharaf.exceptions

// Plain classes, not case classes: a new field can be added with an auxiliary constructor
// without breaking code compiled against the old one.

sealed class SharafException(msg: String, cause: Exception = null) extends RuntimeException(msg, cause)

final class NotFoundException(val resource: String) extends SharafException(s"${resource} not found")

final class RejectedException(val msg: String, val internalMsg: String = "", val cause: Exception = null)
    extends SharafException(msg, cause)

final class MethodNotAllowedException(val msg: String, val internalMsg: String = "", val cause: Exception = null)
    extends SharafException(msg, cause)

final class RequestHandlingException(val cause: Exception) extends SharafException("Request handling error", cause)

/** Malformed request syntax or encoding detected by a server adapter. */
final class BadRequestException(val msg: String) extends SharafException(msg)

/** A request body format that the adapter cannot parse. */
final class UnsupportedMediaTypeException(val msg: String) extends SharafException(msg)

/** A valid HTTP method token not implemented by Sharaf. */
final class UnsupportedMethodException(val method: String) extends SharafException("Unsupported HTTP method")

/** A bounded request parser rejected an oversized body or part. */
final class PayloadTooLargeException(val msg: String) extends SharafException(msg)
