package org.wifformat.json

/** Marks code that only the libraries in this project should use. It can change at any time. */
@RequiresOptIn("This is for the wif-kotlin libraries only, and can change at any time.")
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
public annotation class InternalWifApi
