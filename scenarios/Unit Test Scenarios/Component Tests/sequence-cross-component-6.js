import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 30,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const welcomeRes = http.get(`${baseUrl}/`);
    const findRes = http.get(`${baseUrl}/owners/find`);
    const ownersRes = http.get(`${baseUrl}/owners`);
    const ownerRes = http.get(`${baseUrl}/owners/1`);
    const vetsRes = http.get(`${baseUrl}/vets`);
    const vetsHtmlRes = http.get(`${baseUrl}/vets.html`);

    check(welcomeRes, { 'welcome status is 200': (r) => r.status === 200 });
    check(findRes, { 'owners/find status is 200': (r) => r.status === 200 });
    check(ownersRes, { 'owners status is 200': (r) => r.status === 200 });
    check(ownerRes, { 'owners/1 status is 200': (r) => r.status === 200 });
    check(vetsRes, { 'vets status is 200': (r) => r.status === 200 });
    check(vetsHtmlRes, { 'vets.html status is 200': (r) => r.status === 200 });

    sleep(1);
}

