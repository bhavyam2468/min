package dev.bhavyam.min.modules.contacts

/**
 * Contacts and the call log joined by phone number: each person learns when they last called, and
 * numbers in the log that belong to nobody become [callers]. Rebuilt in memory whenever either side reloads.
 */
internal class Directory(contacts: List<Person>, calls: List<Call>) {
    val people: List<Person>
    val callers: List<Caller>

    init {
        val latest = LinkedHashMap<String, Call>() // the log is newest first
        for (call in calls) latest.putIfAbsent(call.phoneKey, call)
        val known = HashSet<String>()
        people = contacts.map { person ->
            known += person.phoneKeys
            person.seen(person.phoneKeys.mapNotNull(latest::get).maxByOrNull { it.time })
        }
        callers = latest.values.filter { it.phoneKey !in known }.map(::Caller)
    }
}
