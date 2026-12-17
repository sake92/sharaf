package ba.sake.sharaf

import sttp.client4.*
import sttp.model.Part
import ba.sake.formson
import formson.*

/** Test helper: sharaf-core depends only on sttp models, so turning a form into sttp client multipart parts lives here. */
extension [T](value: T)(using rw: formson.FormDataRW[T])
  def toSttpMultipart(options: formson.WriteOptions = formson.WriteOptions.default): Seq[Part[BasicBodyPart]] =
    value.toFormDataMap(options).toSeq.flatMap { (key, values) =>
      values.map {
        case FormValue.Str(value)       => multipart(key, value)
        case FormValue.File(value)      => multipartFile(key, value.toFile)
        case FormValue.ByteArray(value) => multipart(key, value)
      }
    }
