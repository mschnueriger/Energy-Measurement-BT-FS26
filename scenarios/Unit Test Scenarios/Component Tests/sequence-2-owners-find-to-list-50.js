import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
    vus: 1,
    iterations: 50,
};

const baseUrl = __ENV.BASE_URL || 'http://localhost:8080';

export default function () {
    const findRes = http.get(`${baseUrl}/owners/find`);
    const listRes = http.get(`${baseUrl}/owners`);

    check(findRes, {
        'owners/find status is 200': (r) => r.status === 200,
    });

    check(listRes, {
        'owners status is 200': (r) => r.status === 200,
    });

    sleep(1);
}

