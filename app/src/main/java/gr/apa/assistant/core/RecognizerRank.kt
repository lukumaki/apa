package gr.apa.assistant.core

// What one recognition service reports for Greek (checkRecognitionSupport).
data class Support(
    val service: String,
    val isDefault: Boolean,
    val onDevice: Boolean, // Greek installed on the device
    val online: Boolean, // Greek through the service's server
    val installable: Boolean, // Greek supported, but the pack must be downloaded first
) {
    val supported get() = onDevice || online || installable
}

// The default first if it does Greek, then on-device, online, and finally a pack to download.
fun bestGreek(all: List<Support>): String? =
    all.firstOrNull { it.isDefault && it.supported }?.service
        ?: all.firstOrNull { it.onDevice }?.service
        ?: all.firstOrNull { it.online }?.service
        ?: all.firstOrNull { it.installable }?.service

// Order to try the services: the one that worked last time, then the one whose lists show Greek,
// then the others, and services that answered without Greek last.
fun tryOrder(services: List<String>, saved: String?, listed: String?, refusers: List<String>): List<String> {
    val head = listOfNotNull(saved?.takeIf { it in services }, listed)
    return (head + services.filterNot(refusers::contains) + refusers).distinct()
}
