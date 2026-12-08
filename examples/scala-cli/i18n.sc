//> using scala 3.9.0
//> using dep ba.sake::sharaf-potateh:0.25.0
//> using dep io.taig::babel-generic:0.6.0
//> using dep org.ekrich::sconfig:2.1.0
//> using resourceDir resources

import scala.jdk.CollectionConverters.*
import org.ekrich.config.ConfigFactory
import io.taig.babel.{Babel, Decoder, Locale, NonEmptyTranslations, Quantities, StringFormat1, Translation, Translations}
import io.taig.babel.generic.semiauto.deriveDecoder
import ba.sake.sharaf.{*, given}
import ba.sake.sharaf.potateh.PotatehSharafServer

// The app's texts: one case class, one HOCON file per language in resources/i18n/<lang>.conf
case class Messages(title: String, greeting: StringFormat1, customers: Quantities[StringFormat1])
object Messages:
  given Decoder[Messages] = deriveDecoder[Messages]

val i18n = I18n[Messages]("i18n", languages = Seq("en", "de", "bs"), default = "en")

val routes = Routes:
  case GET -> Path() =>
    i18n.withLang {
      val t = i18n.messages
      val count = Request.current.queryParamsRaw.get("n").flatMap(_.headOption).flatMap(_.toIntOption).getOrElse(3)
      Response.withBody(html"""
        <!DOCTYPE html>
        <html lang="${i18n.locale.printLanguageTag}">
        <body>
          <h1>${t.title}</h1>
          <p>${t.greeting("Džemal")}</p>
          <p>${t.customers(count)(count.toString)}</p>
          <p><a href="?lang=en">English</a> | <a href="?lang=de">Deutsch</a> | <a href="?lang=bs">Bosanski</a></p>
        </body>
        </html>
      """)
    }

PotatehSharafServer(routes, "localhost", 8181).start()
println("Started at http://localhost:8181 (try ?lang=de, ?n=1, or an Accept-Language header)")

/** Translations of type `M`, loaded and checked once at startup: a missing key or a bad placeholder fails here, not on a
  * page. Routes wrap their response in [[withLang]] and read [[messages]] inside it.
  */
class I18n[M: Decoder](directory: String, languages: Seq[String], default: String):

  /** The language of the current request, available inside [[withLang]]. */
  case class Lang(locale: Locale, messages: M)

  private val defaultLocale = parse(default)

  private val translations: NonEmptyTranslations[M] =
    val babels = Translations.from(languages.map(parse).map(locale => Translation(locale, load(locale))))
    Decoder[M]
      .decodeAll(babels)
      .fold(error => sys.error(s"Invalid translations in $directory: $error"), identity)
      .withFallback(defaultLocale)
      .getOrElse(sys.error(s"Translations for $default are missing"))

  /** Runs `body` in the request's language: `?lang=` (remembered in a `lang` cookie), then the `lang` cookie, then the
    * best `Accept-Language` match, then the default.
    */
  def withLang(body: Lang ?=> Response[?])(using Request): Response[?] =
    val requested = Request.current.queryParamsRaw.get("lang").flatMap(_.headOption).filter(supported)
    val fromCookie = Request.current.cookies.find(_.name == "lang").map(_.value).filter(supported)
    val locale = requested.orElse(fromCookie).map(parse).orElse(acceptLanguage).getOrElse(defaultLocale)
    val response = body(using Lang(locale, translations(locale)))
    requested.fold(response)(lang => response.settingCookie(Cookie("lang", lang)))

  def messages(using lang: Lang): M = lang.messages
  def locale(using lang: Lang): Locale = lang.locale

  private def supported(tag: String): Boolean =
    Locale.parseLanguageTag(tag).exists(locale => translations.toTranslations.get(locale).isDefined)

  /** Languages from `Accept-Language`, best quality first, e.g. `de-AT,de;q=0.9,en;q=0.8`. */
  private def acceptLanguage(using Request): Option[Locale] =
    val ranges = Request.current.headers
      .getOrElse(HttpString("Accept-Language"), Seq.empty)
      .flatMap(_.split(','))
      .flatMap { range =>
        val parts = range.split(';').map(_.trim)
        val quality = parts.drop(1).find(_.startsWith("q=")).flatMap(_.drop(2).toDoubleOption).getOrElse(1.0)
        Option.when(supported(parts.head))((locale = parse(parts.head), quality = quality))
      }
    ranges.filter(_.quality > 0).sortBy(-_.quality).headOption.map(_.locale)

  private def parse(tag: String): Locale =
    Locale.parseLanguageTag(tag).getOrElse(sys.error(s"Invalid language tag: $tag"))

  /** Reads `<directory>/<lang>.conf` from the classpath into Babel's tree of strings and objects. */
  private def load(locale: Locale): Babel =
    def convert(value: AnyRef): Babel = value match
      case text: String             => Babel.Value(text)
      case obj: java.util.Map[?, ?] => Babel.from(obj.asScala.map((k, v) => (k.toString, convert(v.asInstanceOf[AnyRef]))))
      case other                    => sys.error(s"Unsupported translation value in $locale: $other")
    convert(ConfigFactory.parseResourcesAnySyntax(s"$directory/${locale.printLanguageTag}").resolve().root.unwrapped)
