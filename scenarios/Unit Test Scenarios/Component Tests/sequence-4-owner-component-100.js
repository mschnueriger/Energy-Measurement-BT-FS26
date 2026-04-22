import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 100,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const welcomeRes = http.get(`${baseUrl}/`);
    const findRes = http.get(`${baseUrl}/owners/find`);
    const listRes = http.get(`${baseUrl}/owners`);
    const detailsRes = http.get(`${baseUrl}/owners/1`);

    check(welcomeRes, {
        'welcome status is 200': (r) => r.status === 200,
    });

    check(findRes, {
        'owners/find status is 200': (r) => r.status === 200,
    });

    check(listRes, {
        'owners status is 200': (r) => r.status === 200,
    });

    check(detailsRes, {
        'owners/1 status is 200': (r) => r.status === 200,
    });

    sleep(1);
}

