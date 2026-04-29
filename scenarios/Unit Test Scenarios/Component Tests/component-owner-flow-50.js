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
    const ownerRes = http.get(`${baseUrl}/owners/1`);
    const petEditRes = http.get(`${baseUrl}/owners/1/pets/1/edit`);
    const visitRes = http.get(`${baseUrl}/owners/1/pets/1/visits/new`);

    check(findRes, { 'owners/find status is 200': (r) => r.status === 200 });
    check(listRes, { 'owners status is 200': (r) => r.status === 200 });
    check(ownerRes, { 'owners/1 status is 200': (r) => r.status === 200 });
    check(petEditRes, { 'pet edit status is 200': (r) => r.status === 200 });
    check(visitRes, { 'new visit status is 200': (r) => r.status === 200 });

    sleep(1);
}

